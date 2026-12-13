package ai.docling.client.tester.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ai.docling.client.tester.model.domain.DifferenceCategory;
import ai.docling.client.tester.model.domain.ModelDifference;
import ai.docling.client.tester.model.domain.ModelParityReport;

class ModelParityCheckerTests {
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final ModelParityChecker checker = new ModelParityChecker();

  @Test
  void findsNoDriftWhenTheJavaModelMatches() {
    var report = check(ParityFixtures.SCHEMA, ParityFixtures.InSync.Doc.class);

    assertThat(report.isInSync()).isTrue();
    assertThat(report.schemaVersion()).isEqualTo("1.2.0");
    assertThat(report.javaModel()).isEqualTo(ParityFixtures.InSync.Doc.class.getName());
    // The inline label enum has no schema type of its own, as with DocItemLabel.
    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type)
        .containsExactly(tuple(DifferenceCategory.JAVA_ONLY_TYPE, "Label"));
  }

  @Test
  void reportsEveryKindOfDrift() {
    var report = check(ParityFixtures.SCHEMA, ParityFixtures.Drifted.Doc.class);

    assertThat(report.isInSync()).isFalse();
    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property, ModelDifference::schema, ModelDifference::java)
        .containsExactly(
            tuple(DifferenceCategory.MISSING_TYPE, "Origin", null, "object, used by `Doc.origin`", "-"), tuple(DifferenceCategory.MISSING_TYPE, "PictureItem", null, "object, used by `Doc.items`", "-"), tuple(DifferenceCategory.MISSING_PROPERTY, "Doc", "origin", "Origin | null", "-"), tuple(DifferenceCategory.MISSING_PROPERTY, "Doc", "version", "string", "-"), tuple(DifferenceCategory.TYPE_MISMATCH, "Doc", "items", "array<TextItem | PictureItem>", "List<Item> (items: doesn't accept PictureItem)"), tuple(DifferenceCategory.TYPE_MISMATCH, "TextItem", "label", "enum [text, title]", "Label (lacks `title`)"), tuple(DifferenceCategory.TYPE_MISMATCH, "TextItem", "text", "string", "Integer (the schema has a string)"), tuple(DifferenceCategory.ENUM_VALUES, "Script", null, "`super`", "`extra`"), tuple(DifferenceCategory.DISCRIMINATOR, "Doc", "items", "by `kind`; Java lacks `picture` (PictureItem)", "by `type`; only in Java: `note`"), tuple(DifferenceCategory.REQUIRED, "Doc", "name", "required", "`@Nullable`"), tuple(DifferenceCategory.REQUIRED, "Meta", "summary", "may be null", "non-null"), tuple(DifferenceCategory.OPEN_TYPE, "Meta", null, "`additionalProperties: true`", "no `@JsonAnySetter`"), tuple(DifferenceCategory.JAVA_ONLY_PROPERTY, "TextItem", "legacy", "-", "String"), tuple(DifferenceCategory.JAVA_ONLY_TYPE, "Label", null, "-", "enum"), tuple(DifferenceCategory.UNTYPED_TYPE, "Layer", null, "enum [body, furniture]", "held by `Doc.layer` (String)"), tuple(DifferenceCategory.LOOSE_TYPE, "Doc", "layer", "Layer", "String (a string instead of an enum)"));
  }

  @Test
  void acceptsASubtypeMergedIntoItsBaseAndIgnoresMissingComputedProperties() {
    var report = check(ParityFixtures.MERGED_SCHEMA, ParityFixtures.Merged.Table.class);

    assertThat(report.isInSync()).isTrue();
    assertThat(report.differences())
        .extracting(ModelDifference::category, ModelDifference::type, ModelDifference::property, ModelDifference::java)
        .containsExactly(
            tuple(DifferenceCategory.COMPUTED_PROPERTY, "Table", "grid", "-"), tuple(DifferenceCategory.UNTYPED_TYPE, "RichCell", null, "held by `Table.cells` (List<Cell>)"), tuple(DifferenceCategory.LOOSE_TYPE, "Table", "cells", "List<Cell> (items: Cell has every property of RichCell)"));
  }

  @Test
  void readsTheSchemaFromAFile(@TempDir Path directory) throws IOException {
    var schemaFile = Files.writeString(directory.resolve("DoclingDocument.json"), ParityFixtures.SCHEMA);

    var report = this.checker.check(schemaFile, ParityFixtures.InSync.Doc.class, "2.108.0");

    assertThat(report.doclingCoreVersion()).isEqualTo("2.108.0");
    assertThat(report.isInSync()).isTrue();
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
        """, ai.docling.core.DoclingDocument.class);

    assertThat(report.javaModel()).isEqualTo("ai.docling.core.DoclingDocument");
    assertThat(report.differences())
        .filteredOn(difference -> difference.category() == DifferenceCategory.JAVA_ONLY_PROPERTY)
        .extracting(ModelDifference::type, ModelDifference::property)
        .contains(tuple("DoclingDocument", "texts"), tuple("DoclingDocument", "version"))
        .doesNotContain(tuple("DoclingDocument", "name"));
  }

  private ModelParityReport check(String schema, Class<?> rootType) {
    try {
      JsonNode node = MAPPER.readTree(schema);

      return this.checker.check(node, rootType, "2.108.0");
    }
    catch (IOException e) {
      throw new IllegalArgumentException(e);
    }
  }
}
