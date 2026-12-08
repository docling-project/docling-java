package ai.docling.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ai.docling.core.DoclingDocument.BaseMeta;
import ai.docling.core.DoclingDocument.CodeItem;
import ai.docling.core.DoclingDocument.DocItem;
import ai.docling.core.DoclingDocument.DocItemLabel;
import ai.docling.core.DoclingDocument.FieldHeadingItem;
import ai.docling.core.DoclingDocument.FieldItem;
import ai.docling.core.DoclingDocument.FieldRegionItem;
import ai.docling.core.DoclingDocument.FieldValueItem;
import ai.docling.core.DoclingDocument.FloatingMeta;
import ai.docling.core.DoclingDocument.FormItem;
import ai.docling.core.DoclingDocument.FormulaItem;
import ai.docling.core.DoclingDocument.GroupItem;
import ai.docling.core.DoclingDocument.GroupLabel;
import ai.docling.core.DoclingDocument.InlineGroup;
import ai.docling.core.DoclingDocument.KeyValueItem;
import ai.docling.core.DoclingDocument.ListGroup;
import ai.docling.core.DoclingDocument.ListItem;
import ai.docling.core.DoclingDocument.NodeItem;
import ai.docling.core.DoclingDocument.PictureItem;
import ai.docling.core.DoclingDocument.PictureMeta;
import ai.docling.core.DoclingDocument.SectionHeaderItem;
import ai.docling.core.DoclingDocument.SummaryMetaField;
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
  @SuppressWarnings("deprecation")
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
    assertThat(PictureItem.builder().label(DocItemLabel.CHART).build().labelName()).isEqualTo("chart");
  }

  @Test
  void getLabelIsTheTypedLabelOfEveryDocItem() {
    assertThat(PictureItem.builder().build().getLabel()).isEqualTo(DocItemLabel.PICTURE);
    assertThat(TableItem.builder().build().getLabel()).isEqualTo(DocItemLabel.TABLE);
    assertThat(KeyValueItem.builder().build().getLabel()).isEqualTo(DocItemLabel.KEY_VALUE_REGION);
    assertThat(FormItem.builder().build().getLabel()).isEqualTo(DocItemLabel.FORM);

    assertThat(PictureItem.builder().label(DocItemLabel.CHART).build().getLabel()).isEqualTo(DocItemLabel.CHART);
    assertThat(TableItem.builder().label(DocItemLabel.DOCUMENT_INDEX).build().getLabel()).isEqualTo(DocItemLabel.DOCUMENT_INDEX);

    DocItem text = TextItem.builder().label(DocItemLabel.PARAGRAPH).build();
    assertThat(text.getLabel()).isEqualTo(DocItemLabel.PARAGRAPH);
    assertThat(FieldRegionItem.builder().label(DocItemLabel.FIELD_REGION).build().getLabel()).isEqualTo(DocItemLabel.FIELD_REGION);
    assertThat(FieldItem.builder().label(DocItemLabel.FIELD_ITEM).build().getLabel()).isEqualTo(DocItemLabel.FIELD_ITEM);
  }

  @Test
  void floatingItemLabelsAreReadFromAndWrittenToTheJson() throws Exception {
    String json = """
        {"self_ref": "#/pictures/0", "label": "chart"}""";
    PictureItem chart = MAPPER.readValue(json, PictureItem.class);
    assertThat(chart.getLabel()).isEqualTo(DocItemLabel.CHART);
    assertThat(MAPPER.valueToTree(chart).get("label").asText()).isEqualTo("chart");
    assertThat(MAPPER3.readValue(json, PictureItem.class).getLabel()).isEqualTo(DocItemLabel.CHART);

    String index = """
        {"self_ref": "#/tables/0", "label": "document_index"}""";
    assertThat(MAPPER.readValue(index, TableItem.class).getLabel()).isEqualTo(DocItemLabel.DOCUMENT_INDEX);
    assertThat(MAPPER3.readValue(index, TableItem.class).getLabel()).isEqualTo(DocItemLabel.DOCUMENT_INDEX);

    // a missing or null label takes the default label of the type, like in Python
    assertThat(MAPPER.readValue("{\"self_ref\": \"#/forms/0\"}", FormItem.class).getLabel()).isEqualTo(DocItemLabel.FORM);
    assertThat(MAPPER.readValue("{\"label\": null}", KeyValueItem.class).getLabel()).isEqualTo(DocItemLabel.KEY_VALUE_REGION);
    assertThat(MAPPER3.readValue("{\"label\": null}", KeyValueItem.class).getLabel()).isEqualTo(DocItemLabel.KEY_VALUE_REGION);
  }

  @Test
  void interfacesAddNoJsonProperties() {
    PictureItem picture = PictureItem.builder().selfRef("#/pictures/0").build();
    FieldItem field = FieldItem.builder().selfRef("#/field_items/0").label(DocItemLabel.FIELD_ITEM).build();

    JsonNode picture2 = MAPPER.valueToTree(picture);
    assertThat(picture2.fieldNames()).toIterable().containsExactlyInAnyOrder("self_ref", "label");
    JsonNode field2 = MAPPER.valueToTree(field);
    assertThat(field2.fieldNames()).toIterable().containsExactlyInAnyOrder("self_ref", "label");

    tools.jackson.databind.JsonNode picture3 = MAPPER3.valueToTree(picture);
    assertThat(picture3.propertyNames()).containsExactlyInAnyOrder("self_ref", "label");
    tools.jackson.databind.JsonNode field3 = MAPPER3.valueToTree(field);
    assertThat(field3.propertyNames()).containsExactlyInAnyOrder("self_ref", "label");
  }

  @Test
  void groupsAreReadAsTheSubclassOfTheirLabel() throws Exception {
    String list = """
        {"self_ref": "#/groups/0", "name": "list", "label": "list"}""";
    String inline = """
        {"self_ref": "#/groups/1", "name": "inline", "label": "inline"}""";
    String ordered = """
        {"self_ref": "#/groups/2", "name": "ordered", "label": "ordered_list"}""";
    String section = """
        {"self_ref": "#/groups/3", "name": "section", "label": "section"}""";
    String unlabelled = """
        {"self_ref": "#/groups/4"}""";

    assertThat(MAPPER.readValue(list, GroupItem.class)).isExactlyInstanceOf(ListGroup.class);
    assertThat(MAPPER3.readValue(list, GroupItem.class)).isExactlyInstanceOf(ListGroup.class);
    assertThat(MAPPER.readValue(inline, GroupItem.class)).isExactlyInstanceOf(InlineGroup.class);
    assertThat(MAPPER3.readValue(inline, GroupItem.class)).isExactlyInstanceOf(InlineGroup.class);

    // Python reads ordered_list as a ListGroup labelled list; here the label is kept as it is
    GroupItem orderedGroup = MAPPER.readValue(ordered, GroupItem.class);
    assertThat(orderedGroup).isExactlyInstanceOf(GroupItem.class);
    assertThat(orderedGroup.getLabel()).isEqualTo(GroupLabel.ORDERED_LIST);
    assertThat(MAPPER3.readValue(ordered, GroupItem.class).getLabel()).isEqualTo(GroupLabel.ORDERED_LIST);

    assertThat(MAPPER.readValue(section, GroupItem.class)).isExactlyInstanceOf(GroupItem.class);
    assertThat(MAPPER3.readValue(section, GroupItem.class)).isExactlyInstanceOf(GroupItem.class);
    assertThat(MAPPER.readValue(unlabelled, GroupItem.class)).isExactlyInstanceOf(GroupItem.class);
    assertThat(MAPPER3.readValue(unlabelled, GroupItem.class)).isExactlyInstanceOf(GroupItem.class);

    // the JSON is the same as for a plain GroupItem with that label
    for (String json : List.of(list, inline, ordered, section, unlabelled)) {
      assertThat(tree2(MAPPER.readValue(json, GroupItem.class))).isEqualTo(MAPPER.readTree(json));
      assertThat(tree3(MAPPER3.readValue(json, GroupItem.class))).isEqualTo(MAPPER3.readTree(json));
    }
  }

  @Test
  void listAndInlineGroupsDefaultToTheirLabel() {
    assertThat(ListGroup.builder().build().getLabel()).isEqualTo(GroupLabel.LIST);
    assertThat(InlineGroup.builder().selfRef("#/groups/0").build().getLabel()).isEqualTo(GroupLabel.INLINE);
    assertThat(ListGroup.builder().selfRef("#/groups/0").build().toBuilder().name("items").build().getLabel()).isEqualTo(GroupLabel.LIST);

    // a GroupItem built with a label stays a GroupItem
    assertThat(GroupItem.builder().label(GroupLabel.LIST).build()).isExactlyInstanceOf(GroupItem.class);
  }

  @Test
  void metaClassesFormTheChainOfPython() throws Exception {
    PictureMeta picture = PictureMeta.builder()
        .summary(SummaryMetaField.builder().text("a chart").build())
        .description(DoclingDocument.DescriptionMetaField.builder().text("bars").build())
        .build();
    FloatingMeta floating = picture;
    BaseMeta base = picture;

    assertThat(base.getSummary().getText()).isEqualTo("a chart");
    assertThat(floating.getDescription().getText()).isEqualTo("bars");
    assertThat(picture.toBuilder().build().getDescription().getText()).isEqualTo("bars");

    String json = """
        {"summary": {"text": "a chart"}, "description": {"text": "bars"}}""";
    assertThat(tree2(MAPPER.readValue(json, PictureMeta.class))).isEqualTo(MAPPER.readTree(json));
    assertThat(tree2(MAPPER.readValue(json, FloatingMeta.class))).isEqualTo(MAPPER.readTree(json));
    assertThat(tree3(MAPPER3.readValue(json, PictureMeta.class))).isEqualTo(MAPPER3.readTree(json));
    assertThat(tree3(MAPPER3.readValue(json, FloatingMeta.class))).isEqualTo(MAPPER3.readTree(json));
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
    assertThat(nodeTypes).contains(GroupItem.class, ListGroup.class, InlineGroup.class, TextItem.class, PictureItem.class, TableItem.class, FieldItem.class);

    for (Class<?> type : nodeTypes) {
      Method builder = type.getMethod("builder");
      Object builderInstance = builder.invoke(null);
      NodeItem node = (NodeItem) builder.getReturnType().getMethod("build").invoke(builderInstance);
      assertThatCode(() -> MarkdownSerializer.serializeNode(doc, node)).as(type.getSimpleName()).doesNotThrowAnyException();
    }
  }

  private static JsonNode tree2(Object value) {
    return MAPPER.valueToTree(value);
  }

  private static tools.jackson.databind.JsonNode tree3(Object value) {
    return MAPPER3.valueToTree(value);
  }

  private static List<Class<?>> leafTypes(Class<?> type) {
    List<Class<?>> permitted = type.isSealed() ? Arrays.stream(type.getPermittedSubclasses()).flatMap(subclass -> leafTypes(subclass).stream()).distinct().toList() : List.of();

    // a sealed class is a node type of its own, unlike a sealed interface
    return (type.isInterface() || Modifier.isAbstract(type.getModifiers())) ? permitted : Stream.concat(Stream.of(type), permitted.stream()).toList();
  }
}
