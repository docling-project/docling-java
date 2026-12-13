package ai.docling.client.tester.model.domain;

import java.util.Comparator;

import org.jspecify.annotations.Nullable;

/**
 * One difference between the Java model and the JSON Schema of docling-core's {@code DoclingDocument}.
 *
 * @param category the kind of difference
 * @param type the schema type (or, for {@link DifferenceCategory#JAVA_ONLY_TYPE}, the Java type) it is about
 * @param property the JSON property it is about, or {@code null} for a difference about the whole type
 * @param schema what the schema says
 * @param java what the Java model says
 */
public record ModelDifference(
    DifferenceCategory category,
    String type,
    @Nullable String property,
    String schema,
    String java) {
  /**
   * The order of the report: by category, then type, then property.
   */
  public static final Comparator<ModelDifference> REPORT_ORDER = Comparator.comparing(ModelDifference::category)
      .thenComparing(ModelDifference::type)
      .thenComparing(difference -> (difference.property() != null) ? difference.property() : "");

  /**
   * @return a single line that identifies this difference, used for the fingerprint of a report
   */
  public String line() {
    return String.join("\t", this.category.name(), this.type, (this.property != null) ? this.property : "", this.schema, this.java);
  }
}
