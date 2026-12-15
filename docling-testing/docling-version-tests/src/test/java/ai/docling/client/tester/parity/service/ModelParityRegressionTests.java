package ai.docling.client.tester.parity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ai.docling.client.tester.parity.domain.DifferenceCategory;
import ai.docling.client.tester.parity.domain.ModelDifference;
import ai.docling.client.tester.parity.domain.ModelParityReport;
import ai.docling.core.DoclingDocument;

class ModelParityRegressionTests {
  private static final JsonMapper MAPPER = JsonMapper.builder()
      .build();
  private final ModelParityChecker checker = new ModelParityChecker(MAPPER);

  @ParameterizedTest
  @ValueSource(strings = {
      "examples",
      "default"
  })
  void ignoresDocumentPointersInAnnotations(String keyword) {
    var original = MAPPER.readTree("""
        {"properties":{"ref":{"$ref":"#/$defs/RefItem"}},
         "$defs":{"RefItem":{"properties":{"$ref":{"type":"string"}}}}}
        """);
    var expected = this.checker.check(original, DoclingDocument.TableCell.class, "test");
    var changed = original.deepCopy();
    var property = (ObjectNode) changed.at("/properties/ref");

    if ("examples".equals(keyword)) {
      property.putArray(keyword)
          .addObject()
          .put("$ref", "#/texts/0");
    }
    else {
      property.putObject(keyword)
          .put("$ref", "#/texts/0");
    }

    assertThat(this.checker.check(changed, DoclingDocument.TableCell.class, "test"))
        .isEqualTo(expected);
  }

  @Test
  void reportsNullablePrimitiveInMergedMember() {
    var report = compareSchema("""
        {"properties":{"cell":{"$ref":"#/$defs/RichCell"}},
         "$defs":{"RichCell":{"type":"object","properties":{
           "fillable":{"anyOf":[{"type":"boolean"},{"type":"null"}]}}}}}
        """, Table.class);

    assertThat(report.hasDrift())
        .isTrue();
  }

  @Test
  void reportsExtraPropertiesLostByAMergedMember() {
    var report = compareSchema("""
        {"properties":{"cell":{"$ref":"#/$defs/RichCell"}},
         "$defs":{"RichCell":{"type":"object","additionalProperties":true,
           "properties":{"fillable":{"type":"boolean"}}}}}
        """, Table.class);

    assertThat(report.drift())
        .isNotEmpty();
  }

  @Test
  void checksTypedExtrasForReadAndWriteSupport() {
    var report = compareSchema("""
        {"properties":{"summary":{"type":"string"}},
         "additionalProperties":{"type":"string"}}
        """, ParityFixtures.OpenTypes.ScopedMeta.class);

    assertThat(report.drift())
        .extracting(ModelDifference::category)
        .contains(DifferenceCategory.OPEN_TYPE);
  }

  @Test
  void rejectsIncompatiblePropertiesOfAnObjectStoredInATypedMap() {
    var report = compareSchema("""
        {"properties":{"pages":{"$ref":"#/$defs/PageIndex"}},
         "$defs":{"PageIndex":{"type":"object","properties":{"count":{"type":"integer"}}}}}
        """, Book.class);

    assertThat(report.drift())
        .extracting(ModelDifference::category, ModelDifference::property)
        .contains(tuple(DifferenceCategory.TYPE_MISMATCH, "pages"));
  }

  @Test
  void acceptsCompatiblePropertiesOfAnObjectStoredInATypedMap() {
    var report = compareSchema("""
        {"properties":{"pages":{"$ref":"#/$defs/PageIndex"}},
         "$defs":{"PageIndex":{"type":"object","properties":{"first":{"$ref":"#/$defs/Page"}}},
           "Page":{"type":"object","properties":{"title":{"type":"string"}}}}}
        """, Book.class);

    assertThat(report.drift())
        .isEmpty();
  }

  @Test
  void checksSubtypeRoutingForReferencedLabelEnums() {
    var report = compareSchema("""
        {"properties":{"texts":{"type":"array","items":{"anyOf":[
          {"$ref":"#/$defs/TextItem"},{"$ref":"#/$defs/TitleItem"}]}}},
         "$defs":{
           "TextItem":{"properties":{"label":{"$ref":"#/$defs/TextLabel"}}},
           "TextLabel":{"type":"string","enum":["text","table"]},
           "TitleItem":{"properties":{"label":{"const":"title"}}}}}
        """, DoclingDocument.class);

    assertThat(report.drift())
        .filteredOn(difference -> difference.category() == DifferenceCategory.DISCRIMINATOR)
        .extracting(ModelDifference::schema)
        .anyMatch(description -> description.contains("table"));
  }

  private ModelParityReport compareSchema(String schema, Class<?> root) {
    return this.checker.check(MAPPER.readTree(schema), root, "test");
  }

  record Table(
      Cell cell) {
  }

  record Cell(
      boolean fillable) {
  }

  record Book(
      Map<String, Page> pages) {
  }

  record Page(
      String title) {
  }
}
