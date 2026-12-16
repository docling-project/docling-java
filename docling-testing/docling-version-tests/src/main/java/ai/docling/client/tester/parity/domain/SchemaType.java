package ai.docling.client.tester.parity.domain;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

/**
 * The shape of a value in the JSON Schema that pydantic generates, reduced to what the parity check compares.
 * Annotations such as {@code title}, {@code description}, {@code default}, {@code pattern} and numeric bounds are ignored.
 */
public sealed interface SchemaType {
  /**
   * The prefix of a local reference to a schema type.
   */
  String DEFS_PREFIX = "#/$defs/";

  /**
   * @return a short, readable form, such as {@code array<RefItem>}
   */
  String describe();

  /**
   * Any JSON value (no {@code type}).
   */
  record AnyValue() implements SchemaType {
    @Override
    public String describe() {
      return "any";
    }
  }

  /**
   * A JSON scalar: {@code string}, {@code integer}, {@code number}, {@code boolean} or {@code null}.
   *
   * @param jsonType the JSON Schema type
   */
  record Scalar(
      String jsonType) implements SchemaType {
    @Override
    public String describe() {
      return this.jsonType;
    }
  }

  /**
   * A single allowed value ({@code const}), as pydantic writes for a {@code Literal} with one value.
   *
   * @param value the value
   * @param jsonType the JSON type of the value
   */
  record Const(
      String value,
      String jsonType) implements SchemaType {
    /**
     * @param value the JSON value of a literal or serialized enum constant
     * @return the literal with its JSON scalar type
     */
    public static Const fromValue(JsonNode value) {
      return new Const(value.asString(), jsonTypeOf(value));
    }

    @Override
    public String describe() {
      return "string".equals(this.jsonType) ? "\"%s\"".formatted(this.value) : this.value;
    }
  }

  /**
   * An enum written in place ({@code enum}), as pydantic writes for a {@code Literal} with several values.
   *
   * @param literals the allowed values with their JSON types
   */
  record InlineEnum(
      List<Const> literals) implements SchemaType {
    /**
     * Reads the values from an inline or named enum definition.
     *
     * @param definition a schema with an {@code enum} array
     * @return the enum literals
     */
    public static InlineEnum fromDefinition(JsonNode definition) {
      var literals = definition.path("enum")
          .valueStream()
          .map(Const::fromValue)
          .toList();
      return new InlineEnum(literals);
    }

    /**
     * @return the literal names used in reports and subtype mappings
     */
    public List<String> values() {
      return this.literals.stream()
          .map(Const::value)
          .toList();
    }

    @Override
    public String describe() {
      return "enum [%s]".formatted(String.join(", ", values()));
    }
  }

  /**
   * A reference to a schema type in {@code $defs}.
   *
   * @param name the name of the schema type
   */
  record Ref(
      String name) implements SchemaType {
    @Override
    public String describe() {
      return this.name;
    }
  }

  /**
   * An array of one item type.
   *
   * @param items the item type
   */
  record ArrayOf(
      SchemaType items) implements SchemaType {
    @Override
    public String describe() {
      return "array<%s>".formatted(this.items.describe());
    }
  }

  /**
   * A fixed-length array ({@code prefixItems}), as pydantic writes for a {@code tuple}.
   *
   * @param items the type of each position
   */
  record Tuple(
      List<SchemaType> items) implements SchemaType {
    @Override
    public String describe() {
      return this.items.stream().map(SchemaType::describe).collect(Collectors.joining(", ", "[", "]"));
    }
  }

  /**
   * An object with free-form keys ({@code type: object}), as pydantic writes for a {@code dict}.
   *
   * @param values the type of the values
   */
  record MapOf(
      SchemaType values) implements SchemaType {
    @Override
    public String describe() {
      return "map<string, %s>".formatted(this.values.describe());
    }
  }

  /**
   * One of several types ({@code anyOf} or {@code oneOf}), without {@code null}.
   *
   * @param members the member types
   * @param discriminator the discriminator, if the schema declares one
   */
  record Union(
      List<SchemaType> members,
      @Nullable Discriminator discriminator) implements SchemaType {
    @Override
    public String describe() {
      return this.members.stream().map(SchemaType::describe).collect(Collectors.joining(" | "));
    }
  }

  /**
   * A value inside a container (an array item, a tuple position or a map value) that may also be {@code null}. A property's own nullability is kept in
   * {@link Parsed#nullable()} instead.
   *
   * @param type the type, without {@code null}
   */
  record NullableOf(
      SchemaType type) implements SchemaType {
    @Override
    public String describe() {
      return this.type.describe() + " | null";
    }
  }

  /**
   * The {@code discriminator} of a union.
   *
   * @param propertyName the property whose value selects the member
   * @param mapping each value of the property and the name of the schema type it selects, sorted by value
   */
  record Discriminator(
      String propertyName,
      Map<String, String> mapping) {
  }

  /**
   * A parsed schema type and whether {@code null} is allowed too.
   *
   * @param type the type, without {@code null}
   * @param nullable whether {@code null} is allowed
   */
  record Parsed(
      SchemaType type,
      boolean nullable) {
    /**
     * @return {@link #type()} described, followed by {@code | null} when null is allowed
     */
    public String describe() {
      return this.nullable ? this.type.describe() + " | null" : this.type.describe();
    }

    /**
     * @return the type as the item or value of a container: wrapped in {@link NullableOf} when null is allowed, unless it is only {@code null}
     */
    public SchemaType contained() {
      return (this.nullable && !((this.type instanceof Scalar scalar) && "null".equals(scalar.jsonType()))) ? new NullableOf(this.type) : this.type;
    }
  }

  /**
   * Parses the schema of a property or array item.
   *
   * @param node the schema
   * @return its type and whether it allows null
   */
  static Parsed parse(JsonNode node) {
    if (node.has("$ref")) {
      return new Parsed(new Ref(refName(node.get("$ref").asString())), false);
    }

    var union = node.has("anyOf") ? node.get("anyOf") : node.get("oneOf");

    if (union != null) {
      return parseAlternatives(union, parseDiscriminator(node.get("discriminator")));
    }

    var allOf = node.get("allOf");

    if ((allOf != null) && (allOf.size() == 1)) {
      return parse(allOf.get(0));
    }

    if (node.has("const")) {
      var value = node.get("const");

      return new Parsed(Const.fromValue(value), value.isNull());
    }

    if (node.has("enum")) {
      return new Parsed(InlineEnum.fromDefinition(node), false);
    }

    var type = node.get("type");

    // pydantic writes a union with null as anyOf; a list of scalar types (["string", "null"]) is handled for completeness.
    if ((type != null) && type.isArray()) {
      var alternatives = JsonNodeFactory.instance.arrayNode();
      type.forEach(member -> alternatives.addObject().put("type", member.asString()));

      return parseAlternatives(alternatives, null);
    }

    return switch ((type != null) ? type.asString() : "") {
      case "array" ->
          new Parsed(arrayType(node), false);
      case "object" ->
          new Parsed(new MapOf(node.path("additionalProperties").isObject() ? parse(node.get("additionalProperties")).contained() : new AnyValue()), false);
      case "null" ->
          new Parsed(new Scalar("null"), true);
      case "string", "integer", "number", "boolean" ->
          new Parsed(new Scalar(type.asString()), false);
      default ->
          new Parsed(new AnyValue(), false);
    };
  }

  /**
   * @param ref a local reference, such as {@code #/$defs/RefItem}
   * @return the name of the schema type it references
   */
  static String refName(String ref) {
    if (!ref.startsWith(DEFS_PREFIX)) {
      throw new IllegalArgumentException("Unsupported $ref '%s': only references into $defs are supported".formatted(ref));
    }

    return ref.substring(DEFS_PREFIX.length());
  }

  private static Parsed parseAlternatives(JsonNode alternatives, @Nullable Discriminator discriminator) {
    var nullable = false;
    var members = new ArrayList<SchemaType>();

    for (var alternative : alternatives) {
      var parsed = parse(alternative);
      nullable |= parsed.nullable();

      if (!(parsed.type() instanceof Scalar scalar) || !"null".equals(scalar.jsonType())) {
        members.add(parsed.type());
      }
    }

    if (members.isEmpty()) {
      return new Parsed(new Scalar("null"), true);
    }

    if ((members.size() == 1) && (discriminator == null)) {
      return new Parsed(members.get(0), nullable);
    }

    // pydantic writes str | AnyUrl | Path as several string schemas that differ only in format.
    if (members.stream().allMatch(member -> (member instanceof Scalar scalar) && "string".equals(scalar.jsonType()))) {
      return new Parsed(new Scalar("string"), nullable);
    }

    return new Parsed(new Union(List.copyOf(members), discriminator), nullable);
  }

  private static SchemaType arrayType(JsonNode node) {
    if (node.has("prefixItems")) {
      var items = new ArrayList<SchemaType>();
      node.get("prefixItems").forEach(item -> items.add(parse(item).contained()));

      return new Tuple(List.copyOf(items));
    }

    return new ArrayOf(node.has("items") ? parse(node.get("items")).contained() : new AnyValue());
  }

  private static @Nullable Discriminator parseDiscriminator(@Nullable JsonNode node) {
    if ((node == null) || !node.has("propertyName")) {
      return null;
    }

    var mapping = new TreeMap<String, String>();
    node.path("mapping").properties().forEach(entry -> mapping.put(entry.getKey(), refName(entry.getValue().asString())));

    return new Discriminator(node.get("propertyName").asString(), Collections.unmodifiableSortedMap(mapping));
  }

  private static String jsonTypeOf(JsonNode value) {
    return switch (value.getNodeType()) {
      case BOOLEAN ->
          "boolean";
      case NUMBER ->
          value.isIntegralNumber() ? "integer" : "number";
      case NULL ->
          "null";
      default ->
          "string";
    };
  }
}
