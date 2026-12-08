package ai.docling.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ai.docling.core.DoclingDocument.CodeItem;
import ai.docling.core.DoclingDocument.DocItemLabel;
import ai.docling.core.DoclingDocument.FieldHeadingItem;
import ai.docling.core.DoclingDocument.FieldItem;
import ai.docling.core.DoclingDocument.FieldRegionItem;
import ai.docling.core.DoclingDocument.FieldValueItem;
import ai.docling.core.DoclingDocument.FormItem;
import ai.docling.core.DoclingDocument.FormulaItem;
import ai.docling.core.DoclingDocument.GroupItem;
import ai.docling.core.DoclingDocument.KeyValueItem;
import ai.docling.core.DoclingDocument.ListItem;
import ai.docling.core.DoclingDocument.NodeItem;
import ai.docling.core.DoclingDocument.PictureItem;
import ai.docling.core.DoclingDocument.SectionHeaderItem;
import ai.docling.core.DoclingDocument.TableItem;
import ai.docling.core.DoclingDocument.TextItem;
import ai.docling.core.DoclingDocument.TitleItem;

/**
 * Tests for the common node interfaces, which mirror {@code NodeItem}, {@code DocItem} and
 * {@code FloatingItem} of Python docling-core.
 */
class NodeItemTests {
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private static final JsonMapper MAPPER3 = JsonMapper.builder().build();

  @Test
  void labelNameIsTheNameInTheJson() {
    assertThat(TitleItem.builder().build().labelName()).isEqualTo("title");
    assertThat(SectionHeaderItem.builder().build().labelName()).isEqualTo("section_header");
    assertThat(ListItem.builder().build().labelName()).isEqualTo("list_item");
    assertThat(CodeItem.builder().build().labelName()).isEqualTo("code");
    assertThat(FormulaItem.builder().build().labelName()).isEqualTo("formula");
    assertThat(FieldHeadingItem.builder().build().labelName()).isEqualTo("field_heading");
    assertThat(FieldValueItem.builder().build().labelName()).isEqualTo("field_value");
    assertThat(TextItem.builder().build().labelName()).isEqualTo("text");
    assertThat(PictureItem.builder().build().labelName()).isEqualTo("picture");
    assertThat(TableItem.builder().build().labelName()).isEqualTo("table");
    assertThat(KeyValueItem.builder().build().labelName()).isEqualTo("key_value_region");
    assertThat(FormItem.builder().build().labelName()).isEqualTo("form");
    assertThat(FieldRegionItem.builder().build().labelName()).isEqualTo("field_region");
    assertThat(FieldItem.builder().build().labelName()).isEqualTo("field_item");

    assertThat(SectionHeaderItem.builder().label(DocItemLabel.SECTION_HEADER).build().labelName()).isEqualTo("section_header");
    assertThat(TextItem.builder().label(DocItemLabel.CHECKBOX_SELECTED).build().labelName()).isEqualTo("checkbox_selected");
    assertThat(PictureItem.builder().label("chart").build().labelName()).isEqualTo("chart");
  }

  @Test
  void interfacesAddNoJsonProperties() {
    PictureItem picture = PictureItem.builder().selfRef("#/pictures/0").build();
    FieldItem field = FieldItem.builder().selfRef("#/field_items/0").label(DocItemLabel.FIELD_ITEM).build();

    JsonNode picture2 = MAPPER.valueToTree(picture);
    assertThat(picture2.fieldNames()).toIterable().containsExactlyInAnyOrder("self_ref");
    JsonNode field2 = MAPPER.valueToTree(field);
    assertThat(field2.fieldNames()).toIterable().containsExactlyInAnyOrder("self_ref", "label");

    tools.jackson.databind.JsonNode picture3 = MAPPER3.valueToTree(picture);
    assertThat(picture3.propertyNames()).containsExactlyInAnyOrder("self_ref");
    tools.jackson.databind.JsonNode field3 = MAPPER3.valueToTree(field);
    assertThat(field3.propertyNames()).containsExactlyInAnyOrder("self_ref", "label");
  }

  /**
   * Fails when a node type is added to the sealed hierarchy without handling it in the export: the
   * serializer throws for node types it does not know, instead of dropping their content.
   */
  @Test
  void exportHandlesEveryNodeType() throws Exception {
    DoclingDocument doc = DoclingDocument.builder()
        .name("node types")
        .body(GroupItem.builder().selfRef("#/body").build())
        .build();

    List<Class<?>> nodeTypes = leafTypes(NodeItem.class);
    assertThat(nodeTypes).contains(GroupItem.class, TextItem.class, PictureItem.class, TableItem.class, FieldItem.class);
    for (Class<?> type : nodeTypes) {
      Method builder = type.getMethod("builder");
      Object builderInstance = builder.invoke(null);
      NodeItem node = (NodeItem) builderInstance.getClass().getMethod("build").invoke(builderInstance);
      assertThatCode(() -> MarkdownSerializer.serializeNode(doc, node)).as(type.getSimpleName()).doesNotThrowAnyException();
    }
  }

  private static List<Class<?>> leafTypes(Class<?> type) {
    List<Class<?>> leaves = new ArrayList<>();
    if (type.isSealed()) {
      for (Class<?> permitted : type.getPermittedSubclasses()) {
        for (Class<?> leaf : leafTypes(permitted)) {
          if (!leaves.contains(leaf)) {
            leaves.add(leaf);
          }
        }
      }
    }
    else if (!type.isInterface()) {
      leaves.add(type);
    }
    return leaves;
  }
}
