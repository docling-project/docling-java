package ai.docling.client.tester.parity.service;

import tools.jackson.core.JacksonException;
import tools.jackson.core.TreeNode;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.introspect.BeanPropertyDefinition;
import tools.jackson.databind.json.JsonMapper;

import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Modifier;
import java.math.BigInteger;
import java.net.URI;
import java.net.URL;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.fasterxml.jackson.annotation.Nulls;

import ai.docling.client.tester.parity.domain.DifferenceCategory;
import ai.docling.client.tester.parity.domain.ModelDifference;
import ai.docling.client.tester.parity.domain.ModelParityReport;
import ai.docling.client.tester.parity.domain.SchemaType;
import ai.docling.client.tester.parity.domain.SchemaType.AnyValue;
import ai.docling.client.tester.parity.domain.SchemaType.ArrayOf;
import ai.docling.client.tester.parity.domain.SchemaType.Const;
import ai.docling.client.tester.parity.domain.SchemaType.InlineEnum;
import ai.docling.client.tester.parity.domain.SchemaType.MapOf;
import ai.docling.client.tester.parity.domain.SchemaType.NullableOf;
import ai.docling.client.tester.parity.domain.SchemaType.Ref;
import ai.docling.client.tester.parity.domain.SchemaType.Scalar;
import ai.docling.client.tester.parity.domain.SchemaType.Tuple;
import ai.docling.client.tester.parity.domain.SchemaType.Union;

/**
 * Compares a Java model with the JSON Schema that pydantic generates for docling-core's {@code DoclingDocument}.
 * <p>
 * The schema's root is compared with the Java root type. Every schema type in {@code $defs} is matched by name with the Java class or enum of the same
 * simple name that the root type reaches: its nested types, the types of its properties, their subtypes and their supertypes, within the root type's
 * package. Java properties are read the way Jackson serializes them, so {@code @JsonProperty} names and {@code @JsonIgnore} apply, and nullability is
 * read from JSpecify's {@code @Nullable} and the null handling Jackson applies ({@code @JsonSetter(nulls = ...)} on the property or on its
 * {@code @JsonPOJOBuilder} builder property, the mapper's per-type override, then its default). A custom deserializer isn't inspected.
 * <p>
 * The {@code @JsonAnySetter} check is a presence check on the class Jackson reads into (its {@code @JsonPOJOBuilder} builder when it has one) and its
 * superclasses, paired with a {@code @JsonAnyGetter} on the class or its superclasses for writing the extras back out. It doesn't run a custom
 * deserializer or serializer.
 */
@ApplicationScoped
public class ModelParityChecker {
  private static final int MAX_USAGES = 3;
  private static final String CONTENT_NULLS_FAIL = "`@JsonSetter(contentNulls = Nulls.FAIL)`";

  private final JsonMapper mapper;

  /**
   * Creates a checker using the application's Jackson configuration.
   *
   * @param mapper the mapper used to read schemas and inspect Java types
   */
  public ModelParityChecker(JsonMapper mapper) {
    this.mapper = mapper;
  }

  /**
   * Reads the schema from a file and compares the Java model with it.
   *
   * @param schemaFile the JSON Schema of {@code DoclingDocument}
   * @param rootType the Java type of the document
   * @param doclingCoreVersion the docling-core version the schema was generated from
   * @return the differences
   * @throws JacksonException if the file can't be read or isn't JSON
   */
  public ModelParityReport check(Path schemaFile, Class<?> rootType, String doclingCoreVersion) {
    return check(this.mapper.readTree(schemaFile.toFile()), rootType, doclingCoreVersion);
  }

  /**
   * Compares the Java model with a schema.
   *
   * @param schema the JSON Schema of {@code DoclingDocument}
   * @param rootType the Java type of the document
   * @param doclingCoreVersion the docling-core version the schema was generated from
   * @return the differences
   * @throws IllegalArgumentException if the schema isn't the JSON Schema of a pydantic model
   */
  public ModelParityReport check(JsonNode schema, Class<?> rootType, String doclingCoreVersion) {
    if ((schema == null) || !schema.isObject() || !schema.path("properties").isObject()) {
      throw new IllegalArgumentException("The schema is not the JSON Schema of a pydantic model: it has no properties");
    }

    return new Comparison(schema, rootType).compareModel(doclingCoreVersion);
  }

  private enum Level {
    OK,
    LOOSE,
    MISMATCH
  }

  // A plain rejection says only that the Java type can't hold the schema type (no class for it, or a class that doesn't accept it); a union lists
  // those members without repeating the reason.
  private record Verdict(
      Level level,
      String reason,
      boolean plainRejection) {
    static final Verdict OK = new Verdict(Level.OK, "", false);

    static Verdict loose(String reason) {
      return new Verdict(Level.LOOSE, reason, false);
    }

    static Verdict mismatch(String reason) {
      return new Verdict(Level.MISMATCH, reason, false);
    }

    static Verdict rejection(String reason) {
      return new Verdict(Level.MISMATCH, reason, true);
    }

    Verdict worst(Verdict other) {
      return (other.level().compareTo(this.level) > 0) ? other : this;
    }
  }

  private enum JavaKind {
    STRING,
    INTEGER,
    NUMBER,
    BOOLEAN,
    ENUM,
    ARRAY,
    MAP,
    OBJECT,
    ANY
  }

  // A schema property, by the schema type that declares it.
  private record PropertyKey(
      String owner,
      String property) implements Comparable<PropertyKey> {
    private static final java.util.Comparator<PropertyKey> ORDER = java.util.Comparator.comparing(PropertyKey::owner)
        .thenComparing(PropertyKey::property);

    @Override
    public int compareTo(PropertyKey other) {
      return ORDER.compare(this, other);
    }

    @Override
    public String toString() {
      return this.owner + "." + this.property;
    }
  }

  // A merge that holds only if the pairs in unresolved do.
  private record PendingAbsorption(
      Class<?> javaType,
      String name,
      Set<String> unresolved) {
  }

  // The verdict of a compared property and its Java type, or no Java type when Java lacks the property.
  private record PropertyVerdict(
      Level level,
      @Nullable String javaType) {
  }

  // A Java-only property, reported last unless it belongs to a schema type merged into its Java class.
  private record PendingJavaOnlyProperty(
      ModelDifference difference,
      Class<?> owner) {
  }

  private final class Comparison {
    private final JsonNode schema;
    private final Class<?> rootType;
    private final Map<String, JsonNode> definitions = new TreeMap<>();
    private final Map<String, Class<?>> javaTypes = new TreeMap<>();
    private final Map<JsonNode, SchemaType.Parsed> parsedProperties = new IdentityHashMap<>();
    private final Set<Class<?>> visited = new HashSet<>();
    private final Map<String, SortedSet<PropertyKey>> usages = new TreeMap<>();
    // The verdict and Java type of each compared property, by Type.property, to tell missing types from types held without a class of their own.
    private final Map<PropertyKey, PropertyVerdict> propertyVerdicts = new TreeMap<>();
    // Schema types without a Java class whose properties a Java class has all of (a subtype merged into its base), by the Java class.
    private final Map<Class<?>, Set<String>> absorbed = new HashMap<>();
    // The schema type and Java class pairs whose merge is being compared (outermost first), so that a recursive type is not compared forever.
    private final List<String> mergesInProgress = new ArrayList<>();
    // For a pair in progress, the outer pairs it reached again and took as holding. Its own result only stands if they do.
    private final Map<String, Set<String>> mergeAssumptions = new HashMap<>();
    // Merges that held on such an assumption and are recorded as absorbed once the pairs they assumed have held, or dropped if one failed.
    private final List<PendingAbsorption> pendingAbsorptions = new ArrayList<>();
    // Java properties the schema type doesn't have, checked last against the absorbed schema types.
    private final List<PendingJavaOnlyProperty> javaOnlyProperties = new ArrayList<>();
    private final List<ModelDifference> differences = new ArrayList<>();

    Comparison(JsonNode schema, Class<?> rootType) {
      this.schema = schema;
      this.rootType = rootType;
      schema.path("$defs").properties().forEach(entry -> this.definitions.put(entry.getKey(), entry.getValue()));
    }

    ModelParityReport compareModel(String doclingCoreVersion) {
      var rootName = this.schema.path("title").asString(this.rootType.getSimpleName());
      indexJavaType(this.rootType);
      collectUsages(rootName, this.schema);
      this.definitions.forEach(this::collectUsages);

      this.definitions.forEach(this::compareDefinition);
      compareObject(rootName, this.schema, this.rootType);
      // After the properties, whose verdicts decide whether a type without a Java class is missing or only held untyped.
      this.definitions.forEach((name, definition) -> {
        if (!this.javaTypes.containsKey(name)) {
          reportTypeWithoutJavaClass(name, definition);
        }
      });

      for (var pending : this.javaOnlyProperties) {
        if (!isAbsorbedProperty(pending.owner(), pending.difference().property())) {
          this.differences.add(pending.difference());
        }
      }

      this.javaTypes.forEach((name, type) -> {
        if (!this.definitions.containsKey(name) && (type != this.rootType) && isConcrete(type)) {
          add(DifferenceCategory.JAVA_ONLY_TYPE, name, null, "-", type.isEnum() ? "enum" : "class");
        }
      });

      var version = this.schema.at("/properties/version/default");

      return new ModelParityReport(doclingCoreVersion, version.isString() ? version.asString() : null, this.rootType.getName(), this.differences);
    }

    private void compareDefinition(String name, JsonNode definition) {
      var javaType = this.javaTypes.get(name);

      if (javaType == null) {
        return;
      }

      if (definition.has("enum")) {
        compareEnum(name, definition, javaType);
      }
      else {
        compareObject(name, definition, javaType);
      }
    }

    private void reportTypeWithoutJavaClass(String name, JsonNode definition) {
      var kind = definition.has("enum") ? "enum [%s]".formatted(abbreviate(values(definition))) : "object";

      if (!isHeldUntyped(name, new HashSet<>())) {
        add(DifferenceCategory.MISSING_TYPE, name, null, kind + usedBy(name), "-");
        return;
      }

      var holders = this.usages.get(name).stream()
          .limit(MAX_USAGES)
          .map(user -> "`%s` (%s)".formatted(user, javaTypeOf(user)))
          .collect(Collectors.joining(", "));
      var more = this.usages.get(name).size() - MAX_USAGES;
      add(DifferenceCategory.UNTYPED_TYPE, name, null, kind, "held by " + holders + ((more > 0) ? " and %d more".formatted(more) : ""));
    }

    private String javaTypeOf(PropertyKey user) {
      var verdict = this.propertyVerdicts.get(user);

      return ((verdict == null) || (verdict.javaType() == null)) ? "untyped" : code(verdict.javaType());
    }

    private boolean isAbsorbedProperty(Class<?> javaType, @Nullable String property) {
      return this.absorbed.getOrDefault(javaType, Set.of()).stream()
          .anyMatch(name -> this.definitions.get(name).path("properties").has(property));
    }

    // Every property that uses the type keeps its values (a loose or matching Java type), directly or inside a type that is itself held untyped.
    private boolean isHeldUntyped(String name, Set<String> visiting) {
      if (!visiting.add(name)) {
        return true;
      }

      var users = this.usages.getOrDefault(name, new TreeSet<>());

      if (users.isEmpty()) {
        return false;
      }

      for (var user : users) {
        var verdict = this.propertyVerdicts.get(user);
        var owner = user.owner();

        if (verdict != null) {
          if (verdict.level() == Level.MISMATCH) {
            return false;
          }
        }
        else if (!this.definitions.containsKey(owner) || this.javaTypes.containsKey(owner) || !isHeldUntyped(owner, visiting)) {
          return false;
        }
      }

      return true;
    }

    private void compareEnum(String name, JsonNode definition, Class<?> javaType) {
      if (!javaType.isEnum()) {
        add(DifferenceCategory.TYPE_MISMATCH, name, null, "enum", "class " + javaType.getSimpleName());
        return;
      }

      var schemaValues = values(definition);
      var javaValues = enumValues(javaType);
      var onlyInSchema = schemaValues.stream().filter(value -> !javaValues.contains(value)).toList();
      var onlyInJava = javaValues.stream().filter(value -> !schemaValues.contains(value)).toList();

      if (!onlyInSchema.isEmpty() || !onlyInJava.isEmpty()) {
        add(DifferenceCategory.ENUM_VALUES, name, null, codeList(onlyInSchema), codeList(onlyInJava));
      }
    }

    private void compareObject(String name, JsonNode definition, Class<?> javaType) {
      if (javaType.isEnum()) {
        add(DifferenceCategory.TYPE_MISMATCH, name, null, "object", "enum " + javaType.getSimpleName());
        return;
      }

      var javaProperties = properties(javaType);
      var required = new HashSet<String>();
      definition.path("required").forEach(property -> required.add(property.asString()));

      var schemaProperties = new TreeMap<String, JsonNode>();
      definition.path("properties").properties().forEach(entry -> schemaProperties.put(entry.getKey(), entry.getValue()));

      schemaProperties.forEach((property, propertySchema) -> {
        var parsed = parseProperty(propertySchema);
        var javaProperty = javaProperties.get(property);
        var deprecated = propertySchema.path("deprecated").asBoolean(false) ? ", deprecated" : "";

        if ((javaProperty == null) && propertySchema.path("readOnly").asBoolean(false)) {
          add(DifferenceCategory.COMPUTED_PROPERTY, name, property, code(parsed.describe()) + deprecated, "-");
        }
        else if (javaProperty == null) {
          this.propertyVerdicts.put(new PropertyKey(name, property), new PropertyVerdict(Level.MISMATCH, null));
          add(DifferenceCategory.MISSING_PROPERTY, name, property, code(parsed.describe()) + (required.contains(property) ? ", required" : "") + deprecated, "-");
        }
        else {
          compareProperty(name, property, parsed, deprecated, required.contains(property), javaProperty);
        }
      });

      javaProperties.forEach((property, javaProperty) -> {
        if (!schemaProperties.containsKey(property)) {
          var difference = new ModelDifference(DifferenceCategory.JAVA_ONLY_PROPERTY, name, property, "-", code(describe(javaProperty.getPrimaryType())));
          this.javaOnlyProperties.add(new PendingJavaOnlyProperty(difference, javaType));
        }
      });

      var extras = definition.path("additionalProperties");
      extraPropertyMismatch(extras, javaType).ifPresent(reason -> add(DifferenceCategory.OPEN_TYPE, name, null, code("additionalProperties: %s".formatted(extras)), reason));
    }

    private Optional<String> extraPropertyMismatch(JsonNode extras, Class<?> javaType) {
      if (!extras.isObject() && !(extras.isBoolean() && extras.booleanValue())) {
        return Optional.empty();
      }

      if (!hasAnySetter(javaType)) {
        return Optional.of("no `@JsonAnySetter`");
      }
      else if (!hasAnnotatedMember(javaType, JsonAnyGetter.class)) {
        return Optional.of("`@JsonAnySetter` but no `@JsonAnyGetter`, so the extra properties are not written back");
      }
      else {
        return Optional.empty();
      }
    }

    private void compareProperty(String type, String property, SchemaType.Parsed parsed, String deprecated, boolean required, BeanPropertyDefinition javaProperty) {
      var javaType = javaProperty.getPrimaryType();
      var verdict = compare(parsed.type(), javaType);
      this.propertyVerdicts.put(new PropertyKey(type, property), new PropertyVerdict(verdict.level(), describe(javaType)));

      if (verdict.level() == Level.MISMATCH) {
        add(DifferenceCategory.TYPE_MISMATCH, type, property, code(parsed.describe()) + deprecated, "%s (%s)".formatted(code(describe(javaType)), verdict.reason()));
      }
      else if (verdict.level() == Level.LOOSE) {
        add(DifferenceCategory.LOOSE_TYPE, type, property, code(parsed.describe()) + deprecated, "%s (%s)".formatted(code(describe(javaType)), verdict.reason()));
      }

      polymorphicUnion(parsed.type()).ifPresent(union -> compareDiscriminator(type, property, union, javaType));
      compareContentNulls(type, property, parsed, javaProperty);

      var javaNullable = isNullable(javaProperty);
      var nulls = nullHandling(javaProperty, false);

      if (required && !parsed.nullable() && javaNullable) {
        add(DifferenceCategory.REQUIRED, type, property, "required", "`@Nullable`");
      }
      else if (parsed.nullable() && !javaNullable) {
        var problem = nullMismatch(javaProperty, nulls);

        problem.ifPresentOrElse(
            reason -> add(DifferenceCategory.REQUIRED, type, property, "may be null", reason), () -> add(DifferenceCategory.NULL_AS_EMPTY, type, property, "may be null", "`@JsonSetter(nulls = Nulls.%s)`"
                .formatted(nulls)));
      }
    }

    // A list or map whose items may be null, read by a property whose effective content null handling fails on a null element.
    private void compareContentNulls(String type, String property, SchemaType.Parsed parsed, BeanPropertyDefinition javaProperty) {
      var container = nullableContent(parsed);

      if ((container != null) && (nullHandling(javaProperty, true) == Nulls.FAIL)) {
        add(DifferenceCategory.REQUIRED, type, property, container + " may be null", CONTENT_NULLS_FAIL);
      }
    }

    // `items` or `values` when the list or map of the schema property may hold null elements, else null.
    private static @Nullable String nullableContent(SchemaType.Parsed parsed) {
      return switch (parsed.type()) {
        case ArrayOf array when array.items() instanceof NullableOf ->
            "items";
        case MapOf map when map.values() instanceof NullableOf ->
            "values";
        default ->
            null;
      };
    }

    private Optional<String> nullMismatch(BeanPropertyDefinition property, @Nullable Nulls nulls) {
      if (property.getPrimaryType().isPrimitive()) {
        return Optional.of("primitive %s".formatted(code(describe(property.getPrimaryType()))));
      }
      else if (isNullable(property) || (nulls == Nulls.AS_EMPTY) || (nulls == Nulls.SKIP)) {
        return Optional.empty();
      }
      else {
        return Optional.of("non-null");
      }
    }

    // A union, directly or as the items or values of a container; compared with the Java type's @JsonTypeInfo when it has one or a discriminator.
    private Optional<Union> polymorphicUnion(SchemaType type) {
      return switch (type) {
        case Union union ->
            Optional.of(union);
        case ArrayOf array ->
            polymorphicUnion(array.items());
        case MapOf map ->
            polymorphicUnion(map.values());
        case NullableOf nullable ->
            polymorphicUnion(nullable.type());
        default ->
            Optional.empty();
      };
    }

    private void compareDiscriminator(String type, String property, Union union, JavaType javaType) {
      var target = javaType;

      while ((kindOf(target) == JavaKind.ARRAY) || (kindOf(target) == JavaKind.MAP)) {
        target = target.getContentType();
      }

      // A Map or Object holds every member untyped, which the type comparison already reports.
      if (kindOf(target) != JavaKind.OBJECT) {
        return;
      }

      var discriminator = union.discriminator();
      var typeInfo = findAnnotation(target.getRawClass(), JsonTypeInfo.class);

      if (discriminator == null) {
        // Without a schema discriminator, pydantic still tells the members apart by a const or inline enum, which Jackson must map the same way.
        if (typeInfo != null) {
          compareImpliedDiscriminator(type, property, union, target, typeInfo);
        }

        return;
      }

      var schemaSide = "by `%s`".formatted(discriminator.propertyName());

      if (typeInfo == null) {
        add(DifferenceCategory.DISCRIMINATOR, type, property, schemaSide, "%s has no `@JsonTypeInfo`".formatted(code(describe(target))));
        return;
      }

      var javaProperty = typeInfoProperty(typeInfo);
      var subtypes = subtypeNames(target.getRawClass());
      var defaultImpl = defaultImpl(typeInfo);
      var missing = new ArrayList<String>();
      var mismatched = new ArrayList<String>();

      discriminator.mapping().forEach((value, schemaTypeName) -> {
        var subtype = subtypes.getOrDefault(value, defaultImpl);

        if (subtype == null) {
          missing.add("`%s` (%s)".formatted(value, schemaTypeName));
        }
        else if (!subtype.getSimpleName().equals(schemaTypeName)) {
          mismatched.add("`%s` to %s".formatted(value, subtype.getSimpleName()));
        }
      });

      var extra = subtypes.keySet().stream().filter(value -> !discriminator.mapping().containsKey(value)).map("`%s`"::formatted).toList();

      if (javaProperty.equals(discriminator.propertyName()) && missing.isEmpty() && mismatched.isEmpty() && extra.isEmpty()) {
        return;
      }

      var schemaText = new StringBuilder(schemaSide);
      var javaText = new StringBuilder("by `%s`".formatted(javaProperty));

      if (!missing.isEmpty()) {
        schemaText.append("; Java lacks ").append(String.join(", ", missing));
      }

      if (!mismatched.isEmpty()) {
        javaText.append("; maps ").append(String.join(", ", mismatched));
      }

      if (!extra.isEmpty()) {
        javaText.append("; only in Java: ").append(String.join(", ", extra));
      }

      add(DifferenceCategory.DISCRIMINATOR, type, property, schemaText.toString(), javaText.toString());
    }

    private List<String> discriminatorValues(JsonNode property) {
      return switch (parseProperty(property).type()) {
        case Const constant ->
            List.of(constant.value());
        case InlineEnum inline ->
            inline.values();
        case Ref ref ->
            Optional.ofNullable(this.definitions.get(ref.name()))
                .filter(definition -> definition.has("enum"))
                .map(ModelParityChecker::values)
                .orElseGet(List::of);
        default ->
            List.of();
      };
    }

    private Map<String, Set<String>> collectDiscriminatorOwners(Union union, String property) {
      var owners = new TreeMap<String, Set<String>>();

      for (var member : union.members()) {
        if ((member instanceof Ref ref) && this.definitions.containsKey(ref.name())) {
          var label = this.definitions.get(ref.name()).path("properties").path(property);

          for (var value : discriminatorValues(label)) {
            owners.computeIfAbsent(value, key -> new TreeSet<>())
                .add(ref.name());
          }
        }
      }

      return owners;
    }

    private void compareImpliedDiscriminator(String type, String property, Union union, JavaType target, JsonTypeInfo typeInfo) {
      var javaProperty = typeInfoProperty(typeInfo);
      var subtypes = subtypeNames(target.getRawClass());
      var defaultImpl = defaultImpl(typeInfo);
      var missing = new ArrayList<String>();
      var mismatched = new ArrayList<String>();

      for (var entry : collectDiscriminatorOwners(union, javaProperty).entrySet()) {
        var value = entry.getKey();
        var owners = entry.getValue();
        var subtype = subtypes.getOrDefault(value, defaultImpl);

        if (subtype == null) {
          missing.add("`%s` (%s)".formatted(value, String.join(", ", owners)));
        }
        else if (owners.size() == 1) {
          var expected = this.javaTypes.get(owners.iterator().next());

          if ((expected != null) && (subtype != expected)) {
            mismatched.add("`%s` to %s instead of %s".formatted(value, subtype.getSimpleName(), expected.getSimpleName()));
          }
        }
      }

      if (missing.isEmpty() && mismatched.isEmpty()) {
        return;
      }

      var schemaText = new StringBuilder("by each member's `%s`".formatted(javaProperty));
      var javaText = new StringBuilder("by `%s`".formatted(javaProperty));

      if (!missing.isEmpty()) {
        schemaText.append("; Java lacks ").append(String.join(", ", missing));
      }

      if (!mismatched.isEmpty()) {
        javaText.append("; maps ").append(String.join(", ", mismatched));
      }

      add(DifferenceCategory.DISCRIMINATOR, type, property, schemaText.toString(), javaText.toString());
    }

    private Verdict compare(SchemaType schemaType, JavaType javaType) {
      var kind = kindOf(javaType);

      if (kind == JavaKind.ANY) {
        return (schemaType instanceof AnyValue) ? Verdict.OK : Verdict.loose("accepts any JSON value");
      }

      return switch (schemaType) {
        case AnyValue any ->
            Verdict.mismatch("the schema allows any JSON value");
        case Scalar scalar ->
            compareScalar(scalar.jsonType(), kind);
        case Const constant ->
            compareConst(constant, kind, javaType);
        case InlineEnum inline ->
            compareValues(inline.values(), kind, javaType);
        case Ref ref ->
            compareRef(ref.name(), kind, javaType);
        case ArrayOf array ->
            (kind == JavaKind.ARRAY) ? within("items", compare(array.items(), javaType.getContentType())) : Verdict.mismatch("the schema has an array");
        case Tuple tuple ->
            compareTuple(tuple, kind, javaType);
        case MapOf map ->
            (kind == JavaKind.MAP) ? within("values", compare(map.values(), javaType.getContentType())) : Verdict.mismatch("the schema has a free-form object");
        case Union union ->
            compareUnion(union, javaType);
        case NullableOf nullable ->
            javaType.isPrimitive() ? Verdict.mismatch("a primitive can't hold null") : compare(nullable.type(), javaType);
      };
    }

    private Verdict compareScalar(String jsonType, JavaKind kind) {
      return switch (jsonType) {
        case "string" ->
            switch (kind) {
              case STRING ->
                  Verdict.OK;
              case ENUM ->
                  Verdict.mismatch("an enum rejects other strings");
              default ->
                  Verdict.mismatch("the schema has a string");
            };
        case "integer" ->
            ((kind == JavaKind.INTEGER) || (kind == JavaKind.NUMBER)) ? Verdict.OK : Verdict.mismatch("the schema has an integer");
        case "number" ->
            switch (kind) {
              case NUMBER ->
                  Verdict.OK;
              case INTEGER ->
                  Verdict.mismatch("an integer type loses fractions");
              default ->
                  Verdict.mismatch("the schema has a number");
            };
        case "boolean" ->
            (kind == JavaKind.BOOLEAN) ? Verdict.OK : Verdict.mismatch("the schema has a boolean");
        default ->
            Verdict.OK;
      };
    }

    private Verdict compareConst(Const constant, JavaKind kind, JavaType javaType) {
      if (kind == JavaKind.ENUM) {
        return enumValues(javaType.getRawClass()).contains(constant.value()) ? Verdict.OK : Verdict.mismatch("lacks `%s`".formatted(constant.value()));
      }

      return compareScalar(constant.jsonType(), kind);
    }

    private Verdict compareValues(List<String> values, JavaKind kind, JavaType javaType) {
      return switch (kind) {
        case ENUM -> {
          var javaValues = enumValues(javaType.getRawClass());
          var missing = values.stream().filter(value -> !javaValues.contains(value)).toList();

          yield missing.isEmpty() ? Verdict.OK : Verdict.mismatch("lacks " + codeList(missing));
        }
        case STRING ->
            Verdict.loose("a string instead of an enum");
        default ->
            Verdict.mismatch("the schema has an enum");
      };
    }

    private Verdict compareRef(String name, JavaKind kind, JavaType javaType) {
      var definition = this.definitions.get(name);

      if (definition == null) {
        return Verdict.mismatch("the schema references the unknown type " + name);
      }

      if (definition.has("enum")) {
        // An enum of the same name is compared value by value on its own.
        return ((kind == JavaKind.ENUM) && javaType.getRawClass().getSimpleName().equals(name)) ? Verdict.OK : compareValues(values(definition), kind, javaType);
      }

      var javaDefinition = this.javaTypes.get(name);

      return switch (kind) {
        case OBJECT -> {
          if (javaDefinition == null) {
            yield compareMerged(name, definition, javaType);
          }

          yield javaType.getRawClass().isAssignableFrom(javaDefinition) ? Verdict.OK : Verdict.rejection("doesn't accept " + javaDefinition.getSimpleName());
        }
        case MAP ->
            compareObjectAsMap(name, definition, javaType);
        default ->
            Verdict.mismatch("the schema has " + name);
      };
    }

    private Verdict compareObjectAsMap(String name, JsonNode definition, JavaType javaType) {
      var valueType = javaType.getContentType();
      var loose = Verdict.loose("a map instead of %s".formatted(name));

      if (kindOf(valueType) == JavaKind.ANY) {
        return loose;
      }

      for (var property : definition.path("properties").properties()) {
        var verdict = compare(parseProperty(property.getValue()).contained(), valueType);

        if (verdict.level() == Level.MISMATCH) {
          return Verdict.mismatch("%s.%s cannot be read as %s (%s)".formatted(name, property.getKey(), describe(valueType), verdict.reason()));
        }
      }

      var extras = definition.path("additionalProperties");

      if (extras.isBoolean() && extras.booleanValue()) {
        return Verdict.mismatch("%s allows arbitrary extra values".formatted(name));
      }
      else if (extras.isObject() && (compare(parseProperty(extras).contained(), valueType).level() == Level.MISMATCH)) {
        return Verdict.mismatch("%s allows extra values incompatible with %s".formatted(name, describe(valueType)));
      }
      else {
        return loose;
      }
    }

    private Verdict compareTuple(Tuple tuple, JavaKind kind, JavaType javaType) {
      return switch (kind) {
        case ARRAY ->
            within("items", tuple.items().stream().map(item -> compare(item, javaType.getContentType())).reduce(Verdict.OK, Verdict::worst));
        case OBJECT ->
            acceptsArray(javaType.getRawClass()) ? Verdict.OK : Verdict.mismatch("the schema has a tuple, but %s is read from an object".formatted(javaType.getRawClass()
                .getSimpleName()));
        default ->
            Verdict.mismatch("the schema has a tuple");
      };
    }

    private Verdict compareUnion(Union union, JavaType javaType) {
      var rejected = new ArrayList<String>();
      var loose = new ArrayList<Verdict>();

      for (var member : union.members()) {
        var memberVerdict = compare(member, javaType);

        if (memberVerdict.level() == Level.MISMATCH) {
          // The reason only adds something when it isn't the plain rejection itself, such as the field that keeps a merged subtype out.
          rejected.add(memberVerdict.plainRejection() ? code(member.describe()) : "%s (%s)".formatted(code(member.describe()), memberVerdict.reason()));
        }
        else if (memberVerdict.level() == Level.LOOSE) {
          loose.add(memberVerdict);
        }
      }

      if (!rejected.isEmpty()) {
        return Verdict.rejection("doesn't accept " + String.join(", ", rejected));
      }

      return switch (loose.size()) {
        case 0 ->
            Verdict.OK;
        case 1 ->
            loose.get(0);
        default ->
            (loose.size() == union.members().size()) ? Verdict.loose("untyped for all %d member types".formatted(loose.size())) : Verdict
                .loose("untyped for %d of the %d member types".formatted(loose.size(), union.members().size()));
      };
    }

    // A schema type without a Java class of its own can be merged into a Java class that maps every one of its properties to a type that holds it.
    // Reaching a pair again while it is being compared takes it as holding; the outer comparison decides, and only then is it recorded as absorbed.
    private Verdict compareMerged(String name, JsonNode definition, JavaType javaType) {
      var raw = javaType.getRawClass();

      if (raw.isInterface() || !definition.path("properties").isObject()) {
        return Verdict.rejection("no Java type for " + name);
      }

      var javaProperties = properties(raw);

      if (!definition.path("properties").propertyStream().allMatch(entry -> javaProperties.containsKey(entry.getKey()))) {
        return Verdict.rejection("no Java type for " + name);
      }

      var pair = "%s->%s".formatted(name, raw.getName());
      var outer = this.mergesInProgress.indexOf(pair);

      if (outer >= 0) {
        for (var inner : this.mergesInProgress.subList(outer + 1, this.mergesInProgress.size())) {
          this.mergeAssumptions.computeIfAbsent(inner, key -> new HashSet<>()).add(pair);
        }

        return Verdict.OK;
      }

      this.mergesInProgress.add(pair);
      Verdict mismatch = null;

      try {
        mismatch = mergedMismatch(name, definition, raw, javaProperties);
      }
      finally {
        this.mergesInProgress.remove(this.mergesInProgress.size() - 1);
        resolveAssumptions(pair, mismatch == null);
      }

      if (mismatch != null) {
        this.mergeAssumptions.remove(pair);
        return mismatch;
      }

      var assumed = this.mergeAssumptions.remove(pair);

      if ((assumed == null) || assumed.isEmpty()) {
        this.absorbed.computeIfAbsent(raw, type -> new TreeSet<>()).add(name);
      }
      else {
        this.pendingAbsorptions.add(new PendingAbsorption(raw, name, assumed));
      }

      return Verdict.loose("%s has every property of %s".formatted(raw.getSimpleName(), name));
    }

    // Merges that assumed this pair held are recorded once it did and dropped when it didn't.
    private void resolveAssumptions(String pair, boolean held) {
      for (var pending = this.pendingAbsorptions.iterator(); pending.hasNext();) {
        var absorption = pending.next();

        if (!absorption.unresolved().contains(pair)) {
          continue;
        }

        if (held) {
          absorption.unresolved().remove(pair);

          if (absorption.unresolved().isEmpty()) {
            this.absorbed.computeIfAbsent(absorption.javaType(), type -> new TreeSet<>()).add(absorption.name());
            pending.remove();
          }
        }
        else {
          pending.remove();
        }
      }
    }

    // The first reason the Java class can't hold the schema type, or null when it can.
    private @Nullable Verdict mergedMismatch(String name, JsonNode definition, Class<?> raw, Map<String, BeanPropertyDefinition> javaProperties) {
      var extras = extraPropertyMismatch(definition.path("additionalProperties"), raw);

      if (extras.isPresent()) {
        return Verdict.mismatch("%s cannot preserve extra properties of %s (%s)".formatted(raw.getSimpleName(), name, extras.orElseThrow()));
      }

      var base = this.definitions.get(raw.getSimpleName());

      for (var entry : definition.path("properties").properties()) {
        var property = entry.getKey();
        var javaProperty = javaProperties.get(property);
        var parsed = parseProperty(entry.getValue());
        var verdict = compare(parsed.type(), javaProperty.getPrimaryType());
        // What the base type says about the same property, which compareProperty has already checked.
        var baseParsed = ((base != null) && base.path("properties").has(property)) ? parseProperty(base.path("properties").path(property)) : null;

        if (verdict.level() == Level.MISMATCH) {
          return Verdict.mismatch("%s can't hold %s.%s: %s, %s".formatted(raw.getSimpleName(), name, property, code(describe(javaProperty.getPrimaryType())), verdict.reason()));
        }

        if (parsed.nullable() && ((baseParsed == null) || !baseParsed.nullable())) {
          var problem = nullMismatch(javaProperty, nullHandling(javaProperty, false));

          if (problem.isPresent()) {
            return Verdict.mismatch("%s.%s may be null but Java declares %s".formatted(name, property, problem.orElseThrow()));
          }
        }

        var content = nullableContent(parsed);

        if ((content != null) && ((baseParsed == null) || (nullableContent(baseParsed) == null)) && (nullHandling(javaProperty, true) == Nulls.FAIL)) {
          return Verdict.mismatch("%s.%s %s may be null but Java declares %s".formatted(name, property, content, CONTENT_NULLS_FAIL));
        }
      }

      return null;
    }

    private Verdict within(String part, Verdict verdict) {
      return (verdict.level() == Level.OK) ? verdict : new Verdict(verdict.level(), part + ": " + verdict.reason(), false);
    }

    private void indexJavaType(@Nullable Class<?> type) {
      if ((type == null) || type.isPrimitive() || type.isArray() || type.isAnonymousClass() || type.isLocalClass() || type.isSynthetic() || isBuilder(type) || !type
          .getPackageName().startsWith(this.rootType.getPackageName()) || !this.visited.add(type)) {
        return;
      }

      this.javaTypes.putIfAbsent(type.getSimpleName(), type);

      for (var relatedType : type.getDeclaredClasses()) {
        indexJavaType(relatedType);
      }

      if (type.isSealed()) {
        for (var relatedType : type.getPermittedSubclasses()) {
          indexJavaType(relatedType);
        }
      }

      var subTypes = type.getAnnotation(JsonSubTypes.class);

      if (subTypes != null) {
        for (var relatedType : subTypes.value()) {
          indexJavaType(relatedType.value());
        }
      }

      indexJavaType(type.getSuperclass());

      for (var relatedType : type.getInterfaces()) {
        indexJavaType(relatedType);
      }

      if (!type.isEnum() && !type.isInterface()) {
        for (var property : properties(type).values()) {
          indexJavaType(property.getPrimaryType());
        }
      }
    }

    private void indexJavaType(JavaType type) {
      indexJavaType(type.getRawClass());

      if (type.getContentType() != null) {
        indexJavaType(type.getContentType());
      }

      for (var relatedType : type.getBindings().getTypeParameters()) {
        indexJavaType(relatedType);
      }
    }

    private SchemaType.Parsed parseProperty(JsonNode node) {
      return this.parsedProperties.computeIfAbsent(node, SchemaType::parse);
    }

    private void collectUsages(String owner, JsonNode definition) {
      for (var property : definition.path("properties").properties()) {
        var pending = new ArrayDeque<SchemaType>();
        pending.push(parseProperty(property.getValue()).type());

        while (!pending.isEmpty()) {
          switch (pending.pop()) {
            case Ref ref ->
                this.usages.computeIfAbsent(ref.name(), name -> new TreeSet<>())
                    .add(new PropertyKey(owner, property.getKey()));
            case NullableOf nullable ->
                pending.push(nullable.type());
            case ArrayOf array ->
                pending.push(array.items());
            case MapOf map ->
                pending.push(map.values());
            case Tuple tuple ->
                pending.addAll(tuple.items());
            case Union union ->
                pending.addAll(union.members());
            default -> {
              // Scalar values have no nested schema references.
            }
          }
        }
      }
    }

    private String usedBy(String name) {
      var users = this.usages.getOrDefault(name, new TreeSet<>());

      if (users.isEmpty()) {
        return "";
      }

      var shown = users.stream().limit(MAX_USAGES).map("`%s`"::formatted).collect(Collectors.joining(", "));

      return ", used by " + shown + ((users.size() > MAX_USAGES) ? " and %d more".formatted(users.size() - MAX_USAGES) : "");
    }

    private void add(DifferenceCategory category, String type, @Nullable String property, String schemaSide, String javaSide) {
      this.differences.add(new ModelDifference(category, type, property, schemaSide, javaSide));
    }
  }

  private Map<String, BeanPropertyDefinition> properties(Class<?> type) {
    var config = this.mapper.serializationConfig();
    var javaType = this.mapper.constructType(type);
    var introspector = config.classIntrospectorInstance().forOperation(config);
    var description = introspector.introspectForSerialization(javaType, introspector.introspectClassAnnotations(javaType));
    return description.findProperties()
        .stream()
        .filter(BeanPropertyDefinition::couldSerialize)
        .collect(Collectors.toMap(
            BeanPropertyDefinition::getName, property -> property, (previous, current) -> current, TreeMap::new));
  }

  private List<String> enumValues(Class<?> enumType) {
    var values = new ArrayList<String>();

    for (var constant : enumType.getEnumConstants()) {
      var name = ((Enum<?>) constant).name();

      try {
        if (enumType.getField(name).isAnnotationPresent(JsonEnumDefaultValue.class)) {
          continue;
        }
      }
      catch (NoSuchFieldException e) {
        throw new IllegalStateException("Enum constant %s.%s has no field".formatted(enumType.getName(), name), e);
      }

      values.add(this.mapper.valueToTree(constant).asString());
    }

    return values;
  }

  private static List<String> values(JsonNode definition) {
    var values = new ArrayList<String>();
    definition.path("enum").forEach(value -> values.add(value.asString()));

    return values;
  }

  private static JavaKind kindOf(JavaType type) {
    var raw = type.getRawClass();

    if ((type.isArrayType() && (raw != byte[].class)) || type.isCollectionLikeType()) {
      return JavaKind.ARRAY;
    }

    if (type.isMapLikeType()) {
      return JavaKind.MAP;
    }

    if (raw.isEnum()) {
      return JavaKind.ENUM;
    }

    if (Stream.of(CharSequence.class, URI.class, URL.class, Path.class, UUID.class, Character.class, char.class).anyMatch(text -> text.isAssignableFrom(raw))) {
      return JavaKind.STRING;
    }

    if (Stream.of(Integer.class, int.class, Long.class, long.class, Short.class, short.class, Byte.class, byte.class, BigInteger.class).anyMatch(raw::equals)) {
      return JavaKind.INTEGER;
    }

    if (Number.class.isAssignableFrom(raw) || (raw == double.class) || (raw == float.class)) {
      return JavaKind.NUMBER;
    }

    if ((raw == Boolean.class) || (raw == boolean.class)) {
      return JavaKind.BOOLEAN;
    }

    return ((raw == Object.class) || TreeNode.class.isAssignableFrom(raw)) ? JavaKind.ANY : JavaKind.OBJECT;
  }

  private static String describe(JavaType type) {
    if (type.isArrayType()) {
      return describe(type.getContentType()) + "[]";
    }

    var parameters = type.getBindings().getTypeParameters();
    var name = type.getRawClass().getSimpleName();

    return parameters.isEmpty() ? name : name + parameters.stream().map(ModelParityChecker::describe).collect(Collectors.joining(", ", "<", ">"));
  }

  private static boolean isNullable(BeanPropertyDefinition property) {
    if (property.getPrimaryType().isPrimitive()) {
      return false;
    }

    if (property.getField() != null) {
      var field = property.getField().getAnnotated();

      return field.getAnnotatedType().isAnnotationPresent(Nullable.class) || field.isAnnotationPresent(Nullable.class);
    }

    if (property.getGetter() != null) {
      return property.getGetter().getAnnotated().getAnnotatedReturnType().isAnnotationPresent(Nullable.class);
    }

    return false;
  }

  private static boolean isBuilder(Class<?> type) {
    var name = type.getSimpleName();

    return name.endsWith("Builder") || name.endsWith("BuilderImpl");
  }

  private static boolean isConcrete(Class<?> type) {
    return type.isEnum() || (!type.isInterface() && !Modifier.isAbstract(type.getModifiers()));
  }

  // @JsonAnySetter on the class Jackson reads into: the @JsonPOJOBuilder builder of a @Jacksonized type, or else the type, and their superclasses.
  private boolean hasAnySetter(Class<?> type) {
    var config = this.mapper.deserializationConfig();
    var introspector = config.classIntrospectorInstance().forOperation(config);
    var annotated = introspector.introspectClassAnnotations(this.mapper.constructType(type));
    var builder = config.getAnnotationIntrospector().findPOJOBuilder(config, annotated);

    return hasAnnotatedMember((builder != null) ? builder : type, JsonAnySetter.class);
  }

  private static boolean hasAnnotatedMember(Class<?> type, Class<? extends Annotation> annotation) {
    for (var current = type; (current != null) && (current != Object.class); current = current.getSuperclass()) {
      if (Stream.<AnnotatedElement>concat(Stream.of(current.getDeclaredMethods()), Stream.of(current.getDeclaredFields()))
          .anyMatch(member -> member.isAnnotationPresent(annotation))) {
        return true;
      }
    }

    return false;
  }

  // A @JsonFormat(shape = ARRAY) class, or one with a delegating creator that takes a collection or an array.
  private static boolean acceptsArray(Class<?> type) {
    var format = findAnnotation(type, JsonFormat.class);

    if ((format != null) && (format.shape() == JsonFormat.Shape.ARRAY)) {
      return true;
    }

    return Stream.<java.lang.reflect.Executable>concat(Stream.of(type.getDeclaredConstructors()), Stream.of(type.getDeclaredMethods())
        .filter(method -> Modifier.isStatic(method.getModifiers())))
        .filter(creator -> creator.isAnnotationPresent(JsonCreator.class) && (creator.getParameterCount() == 1))
        .filter(creator -> creator.getAnnotation(JsonCreator.class).mode() != JsonCreator.Mode.PROPERTIES)
        .map(creator -> creator.getParameterTypes()[0])
        .anyMatch(parameter -> parameter.isArray() || Collection.class.isAssignableFrom(parameter));
  }

  // The null handling Jackson applies when the property is read as null: @JsonSetter(nulls = ...) on the field, getter or setter, or on the
  // matching property of the @JsonPOJOBuilder builder the owning type is read through; otherwise the mapper's override for the property type
  // (getConfigOverride), then its default null handling. With content, the same for the items or values of a container (contentNulls).
  // A custom deserializer isn't inspected.
  private @Nullable Nulls nullHandling(BeanPropertyDefinition property, boolean content) {
    var nulls = annotatedNullHandling(property, content);

    if ((nulls == null) && (property.getPrimaryMember() != null)) {
      var builderProperty = builderProperty(property);

      if (builderProperty != null) {
        nulls = annotatedNullHandling(builderProperty, content);
      }
    }

    var config = this.mapper.deserializationConfig();

    if (nulls == null) {
      var override = config.getConfigOverride(property.getRawPrimaryType()).getNullHandling();
      nulls = (override == null) ? null : (content ? override.nonDefaultContentNulls() : override.nonDefaultValueNulls());
    }

    if (nulls == null) {
      var defaults = config.getDefaultNullHandling();
      nulls = (defaults == null) ? null : (content ? defaults.nonDefaultContentNulls() : defaults.nonDefaultValueNulls());
    }

    return nulls;
  }

  private static @Nullable Nulls annotatedNullHandling(BeanPropertyDefinition property, boolean content) {
    return Stream.of(property.getField(), property.getGetter(), property.getSetter(), property.getConstructorParameter())
        .filter(java.util.Objects::nonNull)
        .map(member -> member.getAnnotation(JsonSetter.class))
        .filter(java.util.Objects::nonNull)
        .map(setter -> content ? setter.contentNulls() : setter.nulls())
        .filter(nulls -> nulls != Nulls.DEFAULT)
        .findFirst()
        .orElse(null);
  }

  // The same property on the @JsonPOJOBuilder builder of the class that declares it, if that class is read through one.
  private @Nullable BeanPropertyDefinition builderProperty(BeanPropertyDefinition property) {
    var config = this.mapper.deserializationConfig();
    var introspector = config.classIntrospectorInstance().forOperation(config);
    var owner = this.mapper.constructType(property.getPrimaryMember().getDeclaringClass());
    var builder = config.getAnnotationIntrospector().findPOJOBuilder(config, introspector.introspectClassAnnotations(owner));

    if (builder == null) {
      return null;
    }

    var builderType = this.mapper.constructType(builder);
    var description = introspector.introspectForDeserialization(builderType, introspector.introspectClassAnnotations(builderType));

    return description.findProperties()
        .stream()
        .filter(candidate -> candidate.getInternalName().equals(property.getInternalName()) || candidate.getName().equals(property.getName()))
        .findFirst()
        .orElse(null);
  }

  private static String typeInfoProperty(JsonTypeInfo typeInfo) {
    return typeInfo.property().isEmpty() ? typeInfo.use().getDefaultPropertyName() : typeInfo.property();
  }

  private static @Nullable Class<?> defaultImpl(JsonTypeInfo typeInfo) {
    var defaultImpl = typeInfo.defaultImpl();

    return ((defaultImpl == JsonTypeInfo.class) || (defaultImpl == Void.class)) ? null : defaultImpl;
  }

  // A literal type expression, as a code span so that GitHub doesn't read List<TableCell> as an HTML tag.
  private static String code(String text) {
    return "`" + text + "`";
  }

  private static <A extends Annotation> @Nullable A findAnnotation(Class<?> type, Class<A> annotationType) {
    var queue = new ArrayDeque<Class<?>>(List.of(type));
    var seen = new LinkedHashSet<Class<?>>();

    while (!queue.isEmpty()) {
      var current = queue.pop();

      if (!seen.add(current)) {
        continue;
      }

      var annotation = current.getAnnotation(annotationType);

      if (annotation != null) {
        return annotation;
      }

      if (current.getSuperclass() != null) {
        queue.add(current.getSuperclass());
      }

      queue.addAll(List.of(current.getInterfaces()));
    }

    return null;
  }

  private static Map<String, Class<?>> subtypeNames(Class<?> type) {
    var names = new TreeMap<String, Class<?>>();
    var subTypes = findAnnotation(type, JsonSubTypes.class);

    if (subTypes == null) {
      return names;
    }

    for (var subType : subTypes.value()) {
      Collection<String> subTypeNames = (subType.names().length > 0) ? List.of(subType.names()) : List.of(subType.name());
      var typeName = subType.value().getAnnotation(JsonTypeName.class);

      for (var name : subTypeNames) {
        var effective = !name.isEmpty() ? name : ((typeName != null) ? typeName.value() : subType.value().getSimpleName());
        names.put(effective, subType.value());
      }
    }

    return names;
  }

  private static final int MAX_ENUM_VALUES = 8;

  private static String abbreviate(List<String> values) {
    return (values.size() <= MAX_ENUM_VALUES) ? String.join(", ", values) : String.join(", ", values.subList(0, MAX_ENUM_VALUES)) + " and %d more".formatted(values
        .size() - MAX_ENUM_VALUES);
  }

  private static String codeList(List<String> values) {
    return values.isEmpty() ? "-" : values.stream().map("`%s`"::formatted).collect(Collectors.joining(", "));
  }
}
