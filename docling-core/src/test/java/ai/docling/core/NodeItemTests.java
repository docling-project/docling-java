package ai.docling.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ai.docling.core.DoclingDocument.BaseTextItem;
import ai.docling.core.DoclingDocument.CodeItem;
import ai.docling.core.DoclingDocument.DocItem;
import ai.docling.core.DoclingDocument.DocItemLabel;
import ai.docling.core.DoclingDocument.FieldItem;
import ai.docling.core.DoclingDocument.FieldRegionItem;
import ai.docling.core.DoclingDocument.FloatingItem;
import ai.docling.core.DoclingDocument.FormItem;
import ai.docling.core.DoclingDocument.GroupItem;
import ai.docling.core.DoclingDocument.KeyValueItem;
import ai.docling.core.DoclingDocument.NodeItem;
import ai.docling.core.DoclingDocument.PictureItem;
import ai.docling.core.DoclingDocument.RefItem;
import ai.docling.core.DoclingDocument.SectionHeaderItem;
import ai.docling.core.DoclingDocument.TableItem;
import ai.docling.core.DoclingDocument.TextItem;

/**
 * Tests for the common node interfaces, which mirror {@code NodeItem}, {@code DocItem} and
 * {@code FloatingItem} of Python docling-core.
 */
class NodeItemTests {
  private static final ObjectMapper MAPPER = new ObjectMapper();

  @Test
  void hierarchyMirrorsPythonDoclingCore() {
    assertThat(NodeItem.class).isAssignableFrom(GroupItem.class);
    assertThat(DocItem.class.isAssignableFrom(GroupItem.class)).isFalse();
    assertThat(DocItem.class).isAssignableFrom(BaseTextItem.class);
    assertThat(FloatingItem.class.isAssignableFrom(BaseTextItem.class)).isFalse();
    assertThat(DocItem.class).isAssignableFrom(FieldRegionItem.class);
    assertThat(FloatingItem.class.isAssignableFrom(FieldRegionItem.class)).isFalse();
    assertThat(DocItem.class).isAssignableFrom(FieldItem.class);
    assertThat(FloatingItem.class.isAssignableFrom(FieldItem.class)).isFalse();
    for (Class<?> floating : List.of(PictureItem.class, TableItem.class, KeyValueItem.class, FormItem.class, CodeItem.class)) {
      assertThat(FloatingItem.class).isAssignableFrom(floating);
    }
    assertThat(FloatingItem.class.isAssignableFrom(TextItem.class)).isFalse();
  }

  @Test
  void interfacesExposeTheSharedFields() {
    PictureItem picture = PictureItem.builder()
        .selfRef("#/pictures/0")
        .parent(RefItem.builder().ref("#/body").build())
        .child(RefItem.builder().ref("#/texts/0").build())
        .caption(RefItem.builder().ref("#/texts/1").build())
        .footnote(RefItem.builder().ref("#/texts/2").build())
        .contentLayer(DoclingDocument.ContentLayer.FURNITURE)
        .build();

    NodeItem node = picture;
    assertThat(node.getSelfRef()).isEqualTo("#/pictures/0");
    assertThat(node.getParent().getRef()).isEqualTo("#/body");
    assertThat(node.getChildren()).extracting(RefItem::getRef).containsExactly("#/texts/0");
    assertThat(node.getContentLayer()).isEqualTo(DoclingDocument.ContentLayer.FURNITURE);
    assertThat(node.getMeta()).isNull();

    FloatingItem floating = picture;
    assertThat(floating.getCaptions()).extracting(RefItem::getRef).containsExactly("#/texts/1");
    assertThat(floating.getFootnotes()).extracting(RefItem::getRef).containsExactly("#/texts/2");
    assertThat(floating.getReferences()).isEmpty();
  }

  @Test
  void labelNameIsTheNameInTheJson() {
    assertThat(SectionHeaderItem.builder().label(DocItemLabel.SECTION_HEADER).build().labelName()).isEqualTo("section_header");
    assertThat(TextItem.builder().build().labelName()).isEqualTo("text");
    assertThat(PictureItem.builder().label("chart").build().labelName()).isEqualTo("chart");
    assertThat(PictureItem.builder().build().labelName()).isEqualTo("picture");
    assertThat(TableItem.builder().build().labelName()).isEqualTo("table");
    assertThat(KeyValueItem.builder().build().labelName()).isEqualTo("key_value_region");
    assertThat(FormItem.builder().build().labelName()).isEqualTo("form");
    assertThat(FieldRegionItem.builder().build().labelName()).isEqualTo("field_region");
    assertThat(FieldItem.builder().build().labelName()).isEqualTo("field_item");
  }

  @Test
  void interfacesAddNoJsonProperties() throws Exception {
    JsonNode picture = MAPPER.valueToTree(PictureItem.builder().selfRef("#/pictures/0").build());
    assertThat(picture.fieldNames()).toIterable().containsExactlyInAnyOrder("self_ref");
    JsonNode field = MAPPER.valueToTree(FieldItem.builder().selfRef("#/field_items/0").label(DocItemLabel.FIELD_ITEM).build());
    assertThat(field.fieldNames()).toIterable().containsExactlyInAnyOrder("self_ref", "label");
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
