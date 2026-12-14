package ai.docling.client.tester.parity.domain;

/**
 * The kinds of difference between the Java model and the JSON Schema of docling-core's {@code DoclingDocument}, in the order the report lists them.
 * <p>
 * A drift category means the Java model can lose, reject or add data compared with docling-core, so it makes the report fail and keeps the GitHub issue
 * open. The other categories are notes: the Java model keeps the data, only less strictly typed, which is often a deliberate choice.
 */
public enum DifferenceCategory {
  MISSING_TYPE(
      "Types missing from the Java model", "Schema types that have no Java class or enum of the same name, and whose values the Java model can't hold.", true, true),
  MISSING_PROPERTY(
      "Properties missing from the Java model", "Schema properties that the Java class doesn't map, so they are lost when Java reads and writes a document.", false, true),
  TYPE_MISMATCH(
      "Type mismatches", "Properties whose Java type can't hold every value the schema allows.", false, true),
  ENUM_VALUES(
      "Enum values", "Enum values that only one side has: the docling-core column lists the values Java lacks, the Java column the values the schema lacks.", false, true),
  DISCRIMINATOR(
      "Discriminators", "Unions whose schema `discriminator` doesn't match the `@JsonTypeInfo` and `@JsonSubTypes` of the Java type.", false, true),
  REQUIRED(
      "Required and nullable", "A required schema property that is `@Nullable` in Java, or a property the schema allows to be null that is non-null in Java.", false, true),
  OPEN_TYPE(
      "Additional properties", "Types that the schema leaves open to extra properties (`additionalProperties: true`) but that don't keep them in Java: no `@JsonAnySetter` on the class Jackson reads into, or no `@JsonAnyGetter` to write them back. This is a presence check on the annotations, not a round trip through a custom deserializer.", true, true),
  JAVA_ONLY_PROPERTY(
      "Properties only in the Java model", "Java properties that the schema doesn't have. Java writes them, but docling-core may have renamed or removed them, and it rejects unknown properties on types that forbid extras. Keep backward compatibility in mind before changing them.", false, true),
  COMPUTED_PROPERTY(
      "Computed properties missing from the Java model", "Properties that docling-core computes and writes but never reads (pydantic computed fields, `readOnly` in the schema). Java loses nothing by not mapping them.", false, false),
  NULL_AS_EMPTY(
      "Null read as empty", "Properties the schema allows to be null that Java reads as empty or skips (`@JsonSetter(nulls = ...)`), so a null comes back as an empty value or not at all.", false, false),
  JAVA_ONLY_TYPE(
      "Types only in the Java model", "Concrete Java types with no schema type of the same name. Some are expected, such as an enum that the schema writes out in each property instead of in `$defs`.", true, false),
  UNTYPED_TYPE(
      "Types without a Java class of their own", "Schema types that have no Java class or enum of the same name, but whose values the Java model still keeps, for example as a `String` or a `Map`.", true, false),
  LOOSE_TYPE(
      "Looser Java types", "The Java type accepts more than the schema does, for example a `String` for an enum. Nothing is lost.", false, false);

  private final String title;
  private final String explanation;
  private final boolean typeLevel;
  private final boolean drift;

  DifferenceCategory(String title, String explanation, boolean typeLevel, boolean drift) {
    this.title = title;
    this.explanation = explanation;
    this.typeLevel = typeLevel;
    this.drift = drift;
  }

  /**
   * @return the heading of this category in the report
   */
  public String title() {
    return this.title;
  }

  /**
   * @return one sentence telling the reader what the differences of this category mean
   */
  public String explanation() {
    return this.explanation;
  }

  /**
   * @return whether the differences of this category are about whole types, so that the report has no property column for them
   */
  public boolean typeLevel() {
    return this.typeLevel;
  }

  /**
   * @return whether a difference of this category means the Java model lags behind docling-core, rather than being a note
   */
  public boolean drift() {
    return this.drift;
  }
}
