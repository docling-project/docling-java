package ai.docling.client.tester.parity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

import ai.docling.client.tester.parity.domain.DifferenceCategory;
import ai.docling.client.tester.parity.domain.ModelDifference;
import ai.docling.client.tester.parity.domain.ModelParityReport;
import ai.docling.core.DoclingDocument;

class ModelParityCheckerTests {
  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  private final ModelParityChecker checker = new ModelParityChecker(MAPPER);

  @Test
  void findsNoDriftWhenTheJavaModelMatches() {
    var report = check(ParityFixtures.SCHEMA, ParityFixtures.InSync.Doc.class);

    assertThat(report.hasDrift()).isFalse();
    assertThat(report.schemaVersion()).isEqualTo("1.2.0");
    assertThat(report.javaModel()).isEqualTo(ParityFixtures.InSync.Doc.class.getName());
    // The inline label enum has no schema type of its own, as with DocItemLabel.
    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type)
        .containsExactly(
            tuple(DifferenceCategory.JAVA_ONLY_TYPE, "Label")
        );
  }

  @Test
  void reportsEveryKindOfDrift() {
    var report = check(ParityFixtures.SCHEMA, ParityFixtures.Drifted.Doc.class);

    assertThat(report.hasDrift()).isTrue();
    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property, ModelDifference::schema, ModelDifference::java)
        // @formatter:off
        .containsExactly(
            tuple(DifferenceCategory.MISSING_TYPE, "Origin", null, "object, used by `Doc.origin`", "-"),
            tuple(DifferenceCategory.MISSING_TYPE, "PictureItem", null, "object, used by `Doc.items`", "-"),
            tuple(DifferenceCategory.MISSING_PROPERTY, "Doc", "origin", "`Origin | null`", "-"),
            tuple(DifferenceCategory.MISSING_PROPERTY, "Doc", "version", "`string`", "-"),
            tuple(DifferenceCategory.TYPE_MISMATCH, "Doc", "items", "`array<TextItem | PictureItem>`", "`List<Item>` (items: doesn't accept `PictureItem`)"),
            tuple(DifferenceCategory.TYPE_MISMATCH, "TextItem", "label", "`enum [text, title]`", "`Label` (lacks `title`)"),
            tuple(DifferenceCategory.TYPE_MISMATCH, "TextItem", "text", "`string`", "`Integer` (the schema has a string)"),
            tuple(DifferenceCategory.ENUM_VALUES, "Script", null, "`super`", "`extra`"),
            tuple(DifferenceCategory.DISCRIMINATOR, "Doc", "items", "by `kind`; Java lacks `picture` (PictureItem)", "by `type`; only in Java: `note`"),
            tuple(DifferenceCategory.REQUIRED, "Doc", "name", "required", "`@Nullable`"),
            tuple(DifferenceCategory.REQUIRED, "Meta", "summary", "may be null", "non-null"),
            tuple(DifferenceCategory.OPEN_TYPE, "Meta", null, "`additionalProperties: true`", "no `@JsonAnySetter`"),
            tuple(DifferenceCategory.JAVA_ONLY_PROPERTY, "TextItem", "legacy", "-", "`String`"),
            tuple(DifferenceCategory.JAVA_ONLY_TYPE, "Label", null, "-", "enum"),
            tuple(DifferenceCategory.UNTYPED_TYPE, "Layer", null, "enum [body, furniture]", "held by `Doc.layer` (`String`)"),
            tuple(DifferenceCategory.LOOSE_TYPE, "Doc", "layer", "`Layer`", "`String` (a string instead of an enum)")
        );
        // @formatter:on
  }

  @Test
  void acceptsASubtypeMergedIntoItsBaseAndIgnoresMissingComputedProperties() {
    var report = check(ParityFixtures.MERGED_SCHEMA, ParityFixtures.Merged.Table.class);

    assertThat(report.hasDrift()).isFalse();
    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property, ModelDifference::java)
        // @formatter:off
        .containsExactly(
            tuple(DifferenceCategory.COMPUTED_PROPERTY, "Table", "grid", "-"),
            tuple(DifferenceCategory.UNTYPED_TYPE, "RichCell", null, "held by `Table.cells` (`List<Cell>`)"),
            tuple(DifferenceCategory.LOOSE_TYPE, "Table", "cells", "`List<Cell>` (items: Cell has every property of RichCell)")
        );
        // @formatter:on
  }

  @Test
  void rejectsAMergedSubtypeWhosePropertyTypeDiffers() {
    var report = check(ParityFixtures.MERGED_SCHEMA_WITH_MISMATCHED_REF, ParityFixtures.Merged.Table.class);

    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property, ModelDifference::java)
        // @formatter:off
        .containsExactly(
            tuple(DifferenceCategory.MISSING_TYPE, "RichCell", null, "-"),
            tuple(DifferenceCategory.TYPE_MISMATCH, "Table", "cells", "`List<Cell>` (items: doesn't accept `RichCell` (Cell can't hold RichCell.ref: `String`, the schema has an integer))"),
            tuple(DifferenceCategory.JAVA_ONLY_PROPERTY, "Cell", "ref", "`String`"),
            tuple(DifferenceCategory.COMPUTED_PROPERTY, "Table", "grid", "-")
        );
        // @formatter:on
  }

  @Test
  void comparesARecursiveMergedTypeOnce() {
    var report = check(ParityFixtures.RECURSIVE_MERGED_SCHEMA, ParityFixtures.RecursiveMerge.Forest.class);

    assertThat(report.hasDrift()).isFalse();
    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property)
        .contains(
            tuple(DifferenceCategory.LOOSE_TYPE, "Forest", "tree")
        );
  }

  @Test
  void reportsAnIncompatibleFieldAfterTheRecursiveReferenceOfAMergedMember() {
    var report = check(ParityFixtures.RECURSIVE_MERGED_MEMBER_SCHEMA, ParityFixtures.RecursiveMergedMember.Doc.class);

    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property)
        .contains(tuple(DifferenceCategory.TYPE_MISMATCH, "Doc", "nodes"))
        // RichNode isn't absorbed, so what only Java has still shows.
        .contains(tuple(DifferenceCategory.JAVA_ONLY_PROPERTY, "Node", "children"), tuple(DifferenceCategory.JAVA_ONLY_PROPERTY, "Node", "extra"))
        .doesNotContain(tuple(DifferenceCategory.LOOSE_TYPE, "Doc", "nodes"));
    assertThat(report.differences())
        .filteredOn(difference -> difference.category() == DifferenceCategory.TYPE_MISMATCH)
        .extracting(ModelDifference::java)
        .singleElement()
        .asString()
        .contains("RichNode.extra")
        .contains("the schema has an integer");
  }

  @Test
  void doesNotAbsorbAMergedTypeThatOnlyHeldBecauseOfAnOuterPairThatFailed() {
    var report = check(ParityFixtures.RECURSIVE_MERGED_CYCLE_SCHEMA, ParityFixtures.RecursiveMergedCycle.Doc.class);

    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property)
        .contains(tuple(DifferenceCategory.TYPE_MISMATCH, "Doc", "items"))
        .contains(
            tuple(DifferenceCategory.JAVA_ONLY_PROPERTY, "A", "link"), tuple(DifferenceCategory.JAVA_ONLY_PROPERTY, "A", "bad"),
            // RichB held only by assuming RichA, which failed, so B doesn't absorb it.
            tuple(DifferenceCategory.JAVA_ONLY_PROPERTY, "B", "back")
        );
    assertThat(report.differences())
        .filteredOn(difference -> difference.category() == DifferenceCategory.TYPE_MISMATCH)
        .extracting(ModelDifference::java)
        .singleElement()
        .asString()
        .contains("RichA.bad");
  }

  @Test
  void absorbsBothTypesOfAMergedCycleWhenEveryFieldHolds() {
    var report = check(ParityFixtures.RECURSIVE_MERGED_CYCLE_COMPATIBLE_SCHEMA, ParityFixtures.RecursiveMergedCycle.Doc.class);

    assertThat(report.hasDrift()).isFalse();
    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property)
        .doesNotContain(
            tuple(DifferenceCategory.JAVA_ONLY_PROPERTY, "A", "link"), tuple(DifferenceCategory.JAVA_ONLY_PROPERTY, "B", "back")
        );
  }

  @Test
  void checksTheContentNullsOfAMergedMemberAndStaysQuietByDefault() {
    var rejecting = check(ParityFixtures.MERGED_CONTENT_NULLS_SCHEMA, ParityFixtures.MergedContentNulls.Table.class);
    var lenient = check(ParityFixtures.MERGED_CONTENT_NULLS_SCHEMA, ParityFixtures.MergedContentNulls.LenientTable.class);

    assertThat(rejecting.hasDrift()).isTrue();
    assertThat(rejecting.differences())
        .filteredOn(difference -> difference.category() == DifferenceCategory.TYPE_MISMATCH)
        .extracting(ModelDifference::java)
        .singleElement()
        .asString()
        .contains("RichCell.tags items may be null")
        .contains("contentNulls = Nulls.FAIL");
    assertThat(lenient.hasDrift()).isFalse();
  }

  @Test
  void reportsASharedContentNullsProblemOnceForTheBaseType() {
    var report = check(ParityFixtures.MERGED_SHARED_CONTENT_NULLS_SCHEMA, ParityFixtures.MergedContentNulls.Table.class);

    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property, ModelDifference::schema)
        .contains(tuple(DifferenceCategory.REQUIRED, "Cell", "tags", "items may be null"))
        .doesNotContain(tuple(DifferenceCategory.TYPE_MISMATCH, "Table", "cells", "-"));
    assertThat(report.differences())
        .filteredOn(difference -> difference.category() == DifferenceCategory.TYPE_MISMATCH)
        .isEmpty();
    assertThat(report.differences())
        .filteredOn(difference -> "tags".equals(difference.property()) && (difference.category() != DifferenceCategory.LOOSE_TYPE))
        .hasSize(1);
  }

  @Test
  void rejectsExplicitNullPagesWhenReadingADoclingDocument() {
    assertThatThrownBy(() -> MAPPER.readValue("{\"name\":\"probe\",\"pages\":null}", DoclingDocument.class))
        .isInstanceOf(JacksonException.class)
        .hasMessageContaining("pages cannot be null");
  }

  @Test
  void checksTheEffectiveNullHandlingOfCollectionsAndMaps() {
    var report = check(ParityFixtures.NULLS_SCHEMA, ParityFixtures.NullHandling.Doc.class);

    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property, ModelDifference::schema, ModelDifference::java)
        // @formatter:off
        .containsExactly(
            tuple(DifferenceCategory.REQUIRED, "Doc", "pages", "may be null", "non-null"),
            tuple(DifferenceCategory.NULL_AS_EMPTY, "Doc", "groups", "may be null", "`@JsonSetter(nulls = Nulls.AS_EMPTY)`")
        );
        // @formatter:on
    assertThat(DifferenceCategory.NULL_AS_EMPTY.drift()).isFalse();
  }

  @Test
  void readsNullHandlingFromTheBuilderJacksonReadsThrough() {
    var report = check(ParityFixtures.NULLS_SCHEMA, ParityFixtures.BuilderNullHandling.Doc.class);

    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property, ModelDifference::schema, ModelDifference::java)
        // @formatter:off
        .containsExactlyInAnyOrder(
            tuple(DifferenceCategory.REQUIRED, "Doc", "pages", "may be null", "non-null"),
            tuple(DifferenceCategory.NULL_AS_EMPTY, "Doc", "groups", "may be null", "`@JsonSetter(nulls = Nulls.AS_EMPTY)`"),
            tuple(DifferenceCategory.MISSING_PROPERTY, "Doc", "tags", "`array<string> | null`", "-")
        );
        // @formatter:on
  }

  @Test
  void fallsBackToTheMappersPerTypeNullHandling() {
    var mapper = JsonMapper.builder()
        .withConfigOverride(Map.class, override -> override.setNullHandling(JsonSetter.Value.forValueNulls(Nulls.AS_EMPTY)))
        .build();
    var report = new ModelParityChecker(mapper).check(MAPPER.readTree(ParityFixtures.NULLS_SCHEMA), ParityFixtures.NullHandling.Doc.class, "2.108.0");

    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property, ModelDifference::schema, ModelDifference::java)
        // @formatter:off
        .containsExactlyInAnyOrder(
            tuple(DifferenceCategory.NULL_AS_EMPTY, "Doc", "pages", "may be null", "`@JsonSetter(nulls = Nulls.AS_EMPTY)`"),
            tuple(DifferenceCategory.NULL_AS_EMPTY, "Doc", "groups", "may be null", "`@JsonSetter(nulls = Nulls.AS_EMPTY)`")
        );
        // @formatter:on
  }

  @Test
  void flagsNullItemsOnlyWhereTheContentNullHandlingFails() {
    var report = check(ParityFixtures.CONTENT_NULLS_SCHEMA, ParityFixtures.ContentNulls.Doc.class);

    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property, ModelDifference::schema, ModelDifference::java)
        // @formatter:off
        .containsExactly(
            tuple(DifferenceCategory.REQUIRED, "Doc", "rejecting", "items may be null", "`@JsonSetter(contentNulls = Nulls.FAIL)`"),
            tuple(DifferenceCategory.REQUIRED, "Doc", "values", "values may be null", "`@JsonSetter(contentNulls = Nulls.FAIL)`")
        );
        // @formatter:on
  }

  @Test
  void reportsGridAsJavaOnlyWhenUpstreamRemovesIt() {
    var report = check(ParityFixtures.GRID_REMOVED_SCHEMA, ParityFixtures.GridRemoved.Doc.class);

    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property)
        .containsExactly(tuple(DifferenceCategory.JAVA_ONLY_PROPERTY, "TableData", "grid"));
  }

  @Test
  void checksImpliedDiscriminatorsAgainstTheJacksonSubtypeMappings() {
    var report = check(ParityFixtures.IMPLIED_DISCRIMINATOR_SCHEMA, ParityFixtures.ImpliedDiscriminator.Doc.class);

    // The group labels without a mapping fall back to defaultImpl, so only the texts are reported.
    assertThat(report.differences())
        .filteredOn(difference -> difference.category() == DifferenceCategory.DISCRIMINATOR)
        .extracting(ModelDifference::type, ModelDifference::property, ModelDifference::schema, ModelDifference::java)
        .containsExactly(
            tuple("Doc", "texts", "by each member's `label`; Java lacks `table` (TextItem)", "by `label`; maps `title` to TextItem instead of TitleItem")
        );
  }

  @Test
  void rejectsATupleForAClassReadFromAnObjectButAcceptsAList() {
    var report = check(ParityFixtures.TUPLE_SCHEMA, ParityFixtures.Tuples.Page.class);

    assertThat(report.differences())
        .filteredOn(difference -> difference.category().drift())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property, ModelDifference::schema, ModelDifference::java)
        .containsExactly(
            tuple(DifferenceCategory.TYPE_MISMATCH, "Page", "size", "`[number, number]`", "`Size` (the schema has a tuple, but Size is read from an object)")
        );
  }

  @Test
  void looksForAnySettersOnTheClassJacksonReadsIntoAndForAnyGetters() {
    var report = check(ParityFixtures.OPEN_TYPES_SCHEMA, ParityFixtures.OpenTypes.Doc.class);

    assertThat(report.differences())
        .filteredOn(difference -> difference.category() == DifferenceCategory.OPEN_TYPE)
        .extracting(ModelDifference::type, ModelDifference::java)
        // @formatter:off
        .containsExactly(
            tuple("ScopedMeta", "no `@JsonAnySetter`"),
            tuple("WriteLessMeta", "`@JsonAnySetter` but no `@JsonAnyGetter`, so the extra properties are not written back")
        );
        // @formatter:on
  }

  @Test
  void keepsACustomMetadataKeyThroughARoundTripWhenTheCheckerAcceptsTheType() {
    var meta = MAPPER.readValue("{\"summary\": \"A table\", \"docling_legacy__misc\": {\"source\": \"ocr\"}}", ParityFixtures.OpenTypes.BuiltMeta.class);

    assertThat(MAPPER.readTree(MAPPER.writeValueAsString(meta)))
        .isEqualTo(MAPPER.readTree("{\"summary\": \"A table\", \"docling_legacy__misc\": {\"source\": \"ocr\"}}"));
  }

  @Test
  void readsTheSchemaFromAFile(@TempDir Path directory) throws IOException {
    var schemaFile = Files.writeString(directory.resolve("DoclingDocument.json"), ParityFixtures.SCHEMA);

    var report = this.checker.check(schemaFile, ParityFixtures.InSync.Doc.class, "2.108.0");

    assertThat(report.doclingCoreVersion()).isEqualTo("2.108.0");
    assertThat(report.hasDrift()).isFalse();
  }

  @Test
  void rejectsSomethingThatIsNotTheSchemaOfAModel() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> check("{\"type\": \"object\", \"additionalProperties\": true}", ParityFixtures.InSync.Doc.class))
        .withMessageContaining("no properties");
  }

  @Test
  void comparesTheRealJavaModelWithoutFailing() {
    var report = check("""
        {"title": "DoclingDocument", "required": ["name"], "properties": {"name": {"type": "string"}}}
        """, DoclingDocument.class);

    assertThat(report.javaModel()).isEqualTo("ai.docling.core.DoclingDocument");
    assertThat(report.differences())
        .filteredOn(difference -> difference.category() == DifferenceCategory.JAVA_ONLY_PROPERTY)
        .extracting(ModelDifference::type, ModelDifference::property)
        // @formatter:off
        .contains(
            tuple("DoclingDocument", "texts"),
            tuple("DoclingDocument", "version")
        )
        // @formatter:on
        .doesNotContain(tuple("DoclingDocument", "name"));
  }

  private ModelParityReport check(String schema, Class<?> rootType) {
    return this.checker.check(MAPPER.readTree(schema), rootType, "2.108.0");
  }
}
