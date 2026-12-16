package ai.docling.client.tester.parity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import tools.jackson.databind.exc.InvalidNullException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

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

  @Test
  void keepsJavaOnlyPropertiesWhenAnInnerCycleDependsOnAFailedOuterMerge() {
    // Inner references Middle before Middle reaches Outer. All three depend on the final check of Outer.bad.
    var report = compareSchema("""
        {"properties":{"root":{"$ref":"#/$defs/RichOuter"}},
         "$defs":{
           "Outer":{"properties":{}},
           "Middle":{"properties":{}},
           "Inner":{"properties":{}},
           "RichOuter":{"properties":{"middle":{"$ref":"#/$defs/RichMiddle"},"bad":{"type":"integer"}}},
           "RichMiddle":{"properties":{"inner":{"$ref":"#/$defs/RichInner"},"outer":{"$ref":"#/$defs/RichOuter"}}},
           "RichInner":{"properties":{"middle":{"$ref":"#/$defs/RichMiddle"}}}}}
        """, Cycles.class);

    assertThat(report.drift())
        .filteredOn(difference -> difference.category() == DifferenceCategory.JAVA_ONLY_PROPERTY)
        .extracting(ModelDifference::type, ModelDifference::property)
        // @formatter:off
        .containsExactly(
            tuple("Inner", "middle"),
            tuple("Middle", "inner"),
            tuple("Middle", "outer"),
            tuple("Outer", "bad"),
            tuple("Outer", "middle"));
        // @formatter:on
  }

  record Cycles(
      Outer root) {
  }

  record Outer(
      Middle middle,
      String bad) {
  }

  record Middle(
      Inner inner,
      Outer outer) {
  }

  record Inner(
      Middle middle) {
  }

  @Test
  void acceptsIntegerLiteralsInlineAndByReference() {
    var report = compareSchema("""
        {"properties":{"first":{"enum":[1,2]},"last":{"$ref":"#/$defs/PageNumber"}},
         "$defs":{"PageNumber":{"enum":[2,3],"type":"integer"}}}
        """, PageNumbers.class);

    assertThat(report.drift())
        .isEmpty();
    assertThat(report.notes())
        .filteredOn(difference -> difference.category() == DifferenceCategory.LOOSE_TYPE)
        .extracting(ModelDifference::property)
        .containsExactly("first", "last");
  }

  @Test
  void rejectsAnEnumWithEvenOneIncompatibleLiteral() {
    var report = compareSchema("""
        {"properties":{"first":{"enum":[1,2.5]},"last":{"enum":["1","2"]}}}
        """, PageNumbers.class);

    assertThat(report.drift())
        .filteredOn(difference -> difference.category() == DifferenceCategory.TYPE_MISMATCH)
        .extracting(ModelDifference::property)
        .containsExactly("first", "last");
  }

  @Test
  void distinguishesNumbersFromDigitsSerializedAsStrings() {
    var report = compareSchema("""
        {"properties":{"digit":{"enum":[1,2]}}}
        """, DigitHolder.class);

    assertThat(report.drift())
        .extracting(ModelDifference::category, ModelDifference::property)
        .containsExactly(tuple(DifferenceCategory.TYPE_MISMATCH, "digit"));
  }

  record DigitHolder(
      Digit digit) {
  }

  enum Digit {
    @JsonProperty("1")
    ONE,
    @JsonProperty("2")
    TWO
  }

  record PageNumbers(
      int first,
      int last) {
  }

  @Test
  void detectsFieldsLostWhenTwoTextSubtypesShareALabel() {
    var report = compareSchema("""
        {"properties":{"texts":{"type":"array","items":{"anyOf":[
          {"$ref":"#/$defs/CodeItem"},{"$ref":"#/$defs/TextItem"}]}}},
         "$defs":{
           "CodeItem":{"properties":{"label":{"enum":["code","text"]},"code_language":{"type":"string"}}},
           "TextItem":{"properties":{"label":{"const":"text"}}}}}
        """, DoclingDocument.class);

    assertThat(report.drift())
        .filteredOn(difference -> difference.category() == DifferenceCategory.DISCRIMINATOR)
        .extracting(ModelDifference::java)
        .singleElement()
        .asString()
        .contains("`text` to TextItem", "code_language", "CodeItem");

    var document = MAPPER.readValue("""
        {"name":"probe","texts":[{"self_ref":"#/texts/0","label":"text","text":"x","orig":"x","code_language":"Python"}]}
        """, DoclingDocument.class);
    assertThat(MAPPER.writeValueAsString(document))
        .doesNotContain("code_language");
  }

  @Test
  void acceptsSharedLabelsWhenTheSelectedGroupPreservesInheritedFields() {
    var report = compareSchema("""
        {"properties":{"groups":{"type":"array","items":{"anyOf":[
          {"$ref":"#/$defs/ListGroup"},{"$ref":"#/$defs/GroupItem"}]}}},
         "$defs":{
           "ListGroup":{"properties":{"label":{"const":"list"},"self_ref":{"type":"string"}}},
           "GroupItem":{"properties":{"label":{"enum":["list","chapter"]},"self_ref":{"type":"string"}}}}}
        """, DoclingDocument.class);

    assertThat(report.drift())
        .extracting(ModelDifference::category)
        .doesNotContain(DifferenceCategory.DISCRIMINATOR);
  }

  @Test
  void checksSubtypeRoutingWhenOnlyOneMemberRemains() {
    var report = compareSchema("""
        {"properties":{"texts":{"type":"array","items":{"$ref":"#/$defs/TextItem"}}},
         "$defs":{"TextItem":{"properties":{"label":{"enum":["text","table"]}}}}}
        """, DoclingDocument.class);

    assertThat(report.drift())
        .filteredOn(difference -> difference.category() == DifferenceCategory.DISCRIMINATOR)
        .extracting(ModelDifference::schema)
        .singleElement()
        .asString()
        .contains("table");
  }

  @Test
  void detectsExplicitNullRejectionsOnNullableFieldsAndTuplePositions() {
    var report = compareSchema("""
        {"properties":{
          "name":{"anyOf":[{"type":"string"},{"type":"null"}]},
          "range":{"type":"array","prefixItems":[{"type":"integer"},{"anyOf":[{"type":"integer"},{"type":"null"}]}]}
        }}
        """, NullPolicies.class);

    assertThat(report.drift())
        .extracting(ModelDifference::category, ModelDifference::property, ModelDifference::schema)
        // @formatter:off
        .containsExactly(
            tuple(DifferenceCategory.REQUIRED, "name", "may be null"),
            tuple(DifferenceCategory.REQUIRED, "range", "items may be null"));
        // @formatter:on
    assertThatThrownBy(() -> MAPPER.readValue("{\"name\":null}", NullPolicies.class))
        .isInstanceOf(InvalidNullException.class);
    assertThatThrownBy(() -> MAPPER.readValue("{\"range\":[1,null]}", NullPolicies.class))
        .isInstanceOf(InvalidNullException.class);
  }

  @Test
  void rejectsANullableMergedFieldWhenJacksonForbidsNull() {
    var report = compareSchema("""
        {"properties":{"cell":{"$ref":"#/$defs/RichCell"}},
         "$defs":{"RichCell":{"properties":{"name":{"anyOf":[{"type":"string"},{"type":"null"}]}}}}}
        """, WithPolicies.class);

    assertThat(report.drift())
        .filteredOn(difference -> difference.category() == DifferenceCategory.TYPE_MISMATCH)
        .extracting(ModelDifference::java)
        .singleElement()
        .asString()
        .contains("RichCell.name", "Nulls.FAIL");
  }

  @ParameterizedTest
  @ValueSource(classes = {
      DisabledSetter.class,
      DisabledGetter.class
  })
  void reportsDisabledExtraPropertyAccessors(Class<?> model) {
    var report = compareSchema("""
        {"properties":{},"additionalProperties":true}
        """, model);
    var value = MAPPER.readValue("{\"custom\":1}", model);

    assertThat(MAPPER.writeValueAsString(value))
        .isEqualTo("{}");
    assertThat(report.drift())
        .extracting(ModelDifference::category)
        .containsExactly(DifferenceCategory.OPEN_TYPE);
  }

  @Test
  void requiresAnInputPropertyUnlessTheSchemaFieldIsComputed() {
    var report = compareSchema("""
        {"properties":{"name":{"type":"string"},"summary":{"type":"string","readOnly":true}}}
        """, OutputOnly.class);

    assertThat(report.drift())
        .extracting(ModelDifference::category, ModelDifference::property)
        .containsExactly(tuple(DifferenceCategory.TYPE_MISMATCH, "name"));
    assertThat(MAPPER.readValue("{\"name\":\"changed\"}", OutputOnly.class))
        .extracting(OutputOnly::getName)
        .isEqualTo("default");
  }

  static final class NullPolicies {
    @Nullable
    @JsonSetter(nulls = Nulls.FAIL)
    @JsonProperty("name")
    String name;

    @JsonSetter(contentNulls = Nulls.FAIL)
    @JsonProperty("range")
    List<Integer> range;
  }

  record WithPolicies(
      NullPolicies cell) {
  }

  static final class DisabledSetter {
    private final Map<String, Object> extras = new HashMap<>();

    @JsonAnySetter(enabled = false)
    void putExtra(String key, Object value) {
      this.extras.put(key, value);
    }

    @JsonAnyGetter
    Map<String, Object> extras() {
      return this.extras;
    }
  }

  static final class DisabledGetter {
    private final Map<String, Object> extras = new HashMap<>();

    @JsonAnySetter
    void putExtra(String key, Object value) {
      this.extras.put(key, value);
    }

    @JsonAnyGetter(enabled = false)
    Map<String, Object> extras() {
      return this.extras;
    }
  }

  static final class OutputOnly {
    public String getName() {
      return "default";
    }

    public String getSummary() {
      return "computed";
    }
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
