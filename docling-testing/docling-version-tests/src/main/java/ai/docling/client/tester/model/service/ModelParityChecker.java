package ai.docling.client.tester.model.service;

import java.io.IOException;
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

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.fasterxml.jackson.core.TreeNode;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;

import ai.docling.client.tester.model.domain.DifferenceCategory;
import ai.docling.client.tester.model.domain.ModelDifference;
import ai.docling.client.tester.model.domain.ModelParityReport;
import ai.docling.client.tester.model.domain.SchemaType;
import ai.docling.client.tester.model.domain.SchemaType.AnyValue;
import ai.docling.client.tester.model.domain.SchemaType.ArrayOf;
import ai.docling.client.tester.model.domain.SchemaType.Const;
import ai.docling.client.tester.model.domain.SchemaType.InlineEnum;
import ai.docling.client.tester.model.domain.SchemaType.MapOf;
import ai.docling.client.tester.model.domain.SchemaType.Ref;
import ai.docling.client.tester.model.domain.SchemaType.Scalar;
import ai.docling.client.tester.model.domain.SchemaType.Tuple;
import ai.docling.client.tester.model.domain.SchemaType.Union;

/**
 * Compares a Java model with the JSON Schema that pydantic generates for docling-core's {@code DoclingDocument}.
 * <p>
 * The schema's root is compared with the Java root type. Every schema type in {@code $defs} is matched by name with the Java class or enum of the same
 * simple name that the root type reaches: its nested types, the types of its properties, their subtypes and their supertypes, within the root type's
 * package. Java properties are read the way Jackson serializes them, so {@code @JsonProperty} names and {@code @JsonIgnore} apply, and nullability is
 * read from JSpecify's {@code @Nullable}.
 */
@ApplicationScoped
public class ModelParityChecker {
  private static final int MAX_USAGES = 3;

  private final ObjectMapper mapper = new ObjectMapper();

  /**
   * Reads the schema from a file and compares the Java model with it.
   *
   * @param schemaFile the JSON Schema of {@code DoclingDocument}
   * @param rootType the Java type of the document
   * @param doclingCoreVersion the docling-core version the schema was generated from
   * @return the differences
   * @throws IOException if the file can't be read or isn't JSON
   */
  public ModelParityReport check(Path schemaFile, Class<?> rootType, String doclingCoreVersion) throws IOException {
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

    return new Comparison(schema, rootType).run(doclingCoreVersion);
  }

  private enum Level {
    OK,
    LOOSE,
    MISMATCH
  }

  private record Verdict(
      Level level,
      String reason) {
    static final Verdict OK = new Verdict(Level.OK, "");

    static Verdict loose(String reason) {
      return new Verdict(Level.LOOSE, reason);
    }

    static Verdict mismatch(String reason) {
      return new Verdict(Level.MISMATCH, reason);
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

  private final class Comparison {
    private final JsonNode schema;
    private final Class<?> rootType;
    private final Map<String, JsonNode> definitions = new TreeMap<>();
    private final Map<String, Class<?>> javaTypes = new TreeMap<>();
    private final Set<Class<?>> visited = new HashSet<>();
    private final Map<String, SortedSet<String>> usages = new TreeMap<>();
    // The verdict and Java type of each compared property, by Type.property, to tell missing types from types held without a class of their own.
    private final Map<String, Level> propertyVerdicts = new TreeMap<>();
    private final Map<String, String> propertyJavaTypes = new TreeMap<>();
    // Schema types without a Java class whose properties a Java class has all of (a subtype merged into its base), by the Java class.
    private final Map<Class<?>, Set<String>> absorbed = new HashMap<>();
    // Java properties the schema type doesn't have, checked last against the absorbed schema types.
    private final List<ModelDifference> javaOnlyProperties = new ArrayList<>();
    private final Map<ModelDifference, Class<?>> javaOnlyPropertyOwners = new HashMap<>();
    private final List<ModelDifference> differences = new ArrayList<>();

    Comparison(JsonNode schema, Class<?> rootType) {
      this.schema = schema;
      this.rootType = rootType;
      schema.path("$defs").properties().forEach(entry -> this.definitions.put(entry.getKey(), entry.getValue()));
    }

    ModelParityReport run(String doclingCoreVersion) {
      var rootName = this.schema.path("title").asText(this.rootType.getSimpleName());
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

      this.javaOnlyProperties.stream()
          .filter(difference -> !isAbsorbedProperty(this.javaOnlyPropertyOwners.get(difference), difference.property()))
          .forEach(this.differences::add);

      this.javaTypes.forEach((name, type) -> {
        if (!this.definitions.containsKey(name) && (type != this.rootType) && isConcrete(type)) {
          add(DifferenceCategory.JAVA_ONLY_TYPE, name, null, "-", type.isEnum() ? "enum" : "class");
        }
      });

      var version = this.schema.at("/properties/version/default");

      return new ModelParityReport(doclingCoreVersion, version.isTextual() ? version.asText() : null, this.rootType.getName(), this.differences);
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
          .map(user -> "`%s` (%s)".formatted(user, this.propertyJavaTypes.getOrDefault(user, "untyped")))
          .collect(Collectors.joining(", "));
      var more = this.usages.get(name).size() - MAX_USAGES;
      add(DifferenceCategory.UNTYPED_TYPE, name, null, kind, "held by " + holders + ((more > 0) ? " and %d more".formatted(more) : ""));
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
        var owner = user.substring(0, user.indexOf('.'));

        if (verdict != null) {
          if (verdict == Level.MISMATCH) {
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
      definition.path("required").forEach(property -> required.add(property.asText()));

      var schemaProperties = new TreeMap<String, JsonNode>();
      definition.path("properties").properties().forEach(entry -> schemaProperties.put(entry.getKey(), entry.getValue()));

      schemaProperties.forEach((property, propertySchema) -> {
        var parsed = SchemaType.parse(propertySchema);
        var javaProperty = javaProperties.get(property);
        var deprecated = propertySchema.path("deprecated").asBoolean(false) ? ", deprecated" : "";

        if ((javaProperty == null) && propertySchema.path("readOnly").asBoolean(false)) {
          add(DifferenceCategory.COMPUTED_PROPERTY, name, property, parsed.describe() + deprecated, "-");
        }
        else if (javaProperty == null) {
          this.propertyVerdicts.put(name + "." + property, Level.MISMATCH);
          add(DifferenceCategory.MISSING_PROPERTY, name, property, parsed.describe() + (required.contains(property) ? ", required" : "") + deprecated, "-");
        }
        else {
          compareProperty(name, property, parsed, deprecated, required.contains(property), javaProperty);
        }
      });

      javaProperties.forEach((property, javaProperty) -> {
        if (!schemaProperties.containsKey(property)) {
          var difference = new ModelDifference(DifferenceCategory.JAVA_ONLY_PROPERTY, name, property, "-", describe(javaProperty.getPrimaryType()));
          this.javaOnlyProperties.add(difference);
          this.javaOnlyPropertyOwners.put(difference, javaType);
        }
      });

      var additionalProperties = definition.path("additionalProperties");

      if (additionalProperties.isBoolean() && additionalProperties.booleanValue() && !hasAnySetter(javaType)) {
        add(DifferenceCategory.OPEN_TYPE, name, null, "`additionalProperties: true`", "no `@JsonAnySetter`");
      }
    }

    private void compareProperty(String type, String property, SchemaType.Parsed parsed, String deprecated, boolean required, BeanPropertyDefinition javaProperty) {
      var javaType = javaProperty.getPrimaryType();
      var verdict = compare(parsed.type(), javaType);
      this.propertyVerdicts.put(type + "." + property, verdict.level());
      this.propertyJavaTypes.put(type + "." + property, describe(javaType));

      if (verdict.level() == Level.MISMATCH) {
        add(DifferenceCategory.TYPE_MISMATCH, type, property, parsed.describe() + deprecated, "%s (%s)".formatted(describe(javaType), verdict.reason()));
      }
      else if (verdict.level() == Level.LOOSE) {
        add(DifferenceCategory.LOOSE_TYPE, type, property, parsed.describe() + deprecated, "%s (%s)".formatted(describe(javaType), verdict.reason()));
      }

      discriminatedUnion(parsed.type()).ifPresent(union -> compareDiscriminator(type, property, union, javaType));

      var kind = kindOf(javaType);
      var javaNullable = isNullable(javaProperty);

      if (required && !parsed.nullable() && javaNullable) {
        add(DifferenceCategory.REQUIRED, type, property, "required", "`@Nullable`");
      }
      else if (parsed.nullable() && !javaNullable && (kind != JavaKind.ARRAY) && (kind != JavaKind.MAP)) {
        add(DifferenceCategory.REQUIRED, type, property, "may be null", javaType.isPrimitive() ? "primitive `%s`".formatted(describe(javaType)) : "non-null");
      }
    }

    private Optional<Union> discriminatedUnion(SchemaType type) {
      return switch (type) {
        case Union union when (union.discriminator() != null) ->
            Optional.of(union);
        case ArrayOf array ->
            discriminatedUnion(array.items());
        default ->
            Optional.empty();
      };
    }

    private void compareDiscriminator(String type, String property, Union union, JavaType javaType) {
      var discriminator = union.discriminator();
      var target = (kindOf(javaType) == JavaKind.ARRAY) ? javaType.getContentType() : javaType;

      // A Map or Object holds every member untyped, which the type comparison already reports.
      if (kindOf(target) != JavaKind.OBJECT) {
        return;
      }

      var typeInfo = findAnnotation(target.getRawClass(), JsonTypeInfo.class);
      var schemaSide = "by `%s`".formatted(discriminator.propertyName());

      if (typeInfo == null) {
        add(DifferenceCategory.DISCRIMINATOR, type, property, schemaSide, "`%s` has no `@JsonTypeInfo`".formatted(describe(target)));
        return;
      }

      var javaProperty = typeInfo.property().isEmpty() ? typeInfo.use().getDefaultPropertyName() : typeInfo.property();
      var subtypes = subtypeNames(target.getRawClass());
      var missing = new ArrayList<String>();
      var mismatched = new ArrayList<String>();

      discriminator.mapping().forEach((value, schemaTypeName) -> {
        var subtype = subtypes.get(value);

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
          if ((javaDefinition == null) && hasEveryProperty(javaType.getRawClass(), definition)) {
            this.absorbed.computeIfAbsent(javaType.getRawClass(), type -> new TreeSet<>()).add(name);
            yield Verdict.loose("%s has every property of %s".formatted(javaType.getRawClass().getSimpleName(), name));
          }

          if (javaDefinition == null) {
            yield Verdict.mismatch("no Java type for " + name);
          }

          yield javaType.getRawClass().isAssignableFrom(javaDefinition) ? Verdict.OK : Verdict.mismatch("doesn't accept " + javaDefinition.getSimpleName());
        }
        case MAP ->
            Verdict.loose("a map instead of " + name);
        default ->
            Verdict.mismatch("the schema has " + name);
      };
    }

    private Verdict compareTuple(Tuple tuple, JavaKind kind, JavaType javaType) {
      return switch (kind) {
        case ARRAY ->
            within("items", tuple.items().stream().map(item -> compare(item, javaType.getContentType())).reduce(Verdict.OK, Verdict::worst));
        case OBJECT ->
            Verdict.OK;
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
          rejected.add(member.describe());
        }
        else if (memberVerdict.level() == Level.LOOSE) {
          loose.add(memberVerdict);
        }
      }

      if (!rejected.isEmpty()) {
        return Verdict.mismatch("doesn't accept " + String.join(", ", rejected));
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

    private boolean hasEveryProperty(Class<?> javaType, JsonNode definition) {
      if (javaType.isInterface() || !definition.path("properties").isObject()) {
        return false;
      }

      var javaProperties = properties(javaType).keySet();

      return definition.path("properties").propertyStream().allMatch(entry -> javaProperties.contains(entry.getKey()));
    }

    private Verdict within(String part, Verdict verdict) {
      return (verdict.level() == Level.OK) ? verdict : new Verdict(verdict.level(), part + ": " + verdict.reason());
    }

    private void indexJavaType(@Nullable Class<?> type) {
      if ((type == null) || type.isPrimitive() || type.isArray() || type.isAnonymousClass() || type.isLocalClass() || type.isSynthetic() || isBuilder(type) || !type
          .getPackageName().startsWith(this.rootType.getPackageName()) || !this.visited.add(type)) {
        return;
      }

      this.javaTypes.putIfAbsent(type.getSimpleName(), type);
      Stream.of(type.getDeclaredClasses()).forEach(this::indexJavaType);

      if (type.isSealed()) {
        Stream.of(type.getPermittedSubclasses()).forEach(this::indexJavaType);
      }

      var subTypes = type.getAnnotation(JsonSubTypes.class);

      if (subTypes != null) {
        Stream.of(subTypes.value()).map(JsonSubTypes.Type::value).forEach(this::indexJavaType);
      }

      indexJavaType(type.getSuperclass());
      Stream.of(type.getInterfaces()).forEach(this::indexJavaType);

      if (!type.isEnum() && !type.isInterface()) {
        properties(type).values().forEach(property -> indexJavaType(property.getPrimaryType()));
      }
    }

    private void indexJavaType(JavaType type) {
      indexJavaType(type.getRawClass());

      if (type.getContentType() != null) {
        indexJavaType(type.getContentType());
      }

      type.getBindings().getTypeParameters().forEach(this::indexJavaType);
    }

    private void collectUsages(String owner, JsonNode definition) {
      definition.path("properties").properties().forEach(entry -> {
        var refs = new ArrayDeque<JsonNode>(List.of(entry.getValue()));

        while (!refs.isEmpty()) {
          var node = refs.pop();

          if (node.has("$ref") && node.get("$ref").isTextual()) {
            this.usages.computeIfAbsent(SchemaType.refName(node.get("$ref").asText()), name -> new TreeSet<>()).add(owner + "." + entry.getKey());
          }

          node.forEach(refs::push);
        }
      });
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
    var description = this.mapper.getSerializationConfig().introspect(this.mapper.constructType(type));
    var properties = new TreeMap<String, BeanPropertyDefinition>();
    description.findProperties().stream().filter(BeanPropertyDefinition::couldSerialize).forEach(property -> properties.put(property.getName(), property));

    return properties;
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

      values.add(this.mapper.valueToTree(constant).asText());
    }

    return values;
  }

  private static List<String> values(JsonNode definition) {
    var values = new ArrayList<String>();
    definition.path("enum").forEach(value -> values.add(value.asText()));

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

  // @JsonAnySetter on the type, a supertype or one of their nested types (the builder of a @Jacksonized type).
  private static boolean hasAnySetter(Class<?> type) {
    for (var current = type; (current != null) && (current != Object.class); current = current.getSuperclass()) {
      var candidates = new ArrayList<Class<?>>(List.of(current));
      candidates.addAll(List.of(current.getDeclaredClasses()));

      for (var candidate : candidates) {
        if (Stream.<AnnotatedElement>concat(Stream.of(candidate.getDeclaredMethods()), Stream.of(candidate.getDeclaredFields()))
            .anyMatch(member -> member.isAnnotationPresent(JsonAnySetter.class))) {
          return true;
        }
      }
    }

    return false;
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
