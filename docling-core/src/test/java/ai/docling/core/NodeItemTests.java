package ai.docling.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
import ai.docling.core.DoclingDocument.TrackItem;

/**
 * Tests for the common node interfaces, which mirror {@code NodeItem}, {@code DocItem} and
 * {@code FloatingItem} of Python docling-core.
 */
class NodeItemTests {
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private static final JsonMapper MAPPER3 = JsonMapper.builder().build();

  /** The default label of every concrete {@link DocItem} type. */
  private static final Map<Class<?>, DocItemLabel> DEFAULT_LABELS = new LinkedHashMap<>();

  static {
    DEFAULT_LABELS.put(TitleItem.class, DocItemLabel.TITLE);
    DEFAULT_LABELS.put(SectionHeaderItem.class, DocItemLabel.SECTION_HEADER);
    DEFAULT_LABELS.put(FieldHeadingItem.class, DocItemLabel.FIELD_HEADING);
    DEFAULT_LABELS.put(ListItem.class, DocItemLabel.LIST_ITEM);
    DEFAULT_LABELS.put(CodeItem.class, DocItemLabel.CODE);
    DEFAULT_LABELS.put(FormulaItem.class, DocItemLabel.FORMULA);
    DEFAULT_LABELS.put(TextItem.class, DocItemLabel.TEXT);
    DEFAULT_LABELS.put(FieldValueItem.class, DocItemLabel.FIELD_VALUE);
    DEFAULT_LABELS.put(PictureItem.class, DocItemLabel.PICTURE);
    DEFAULT_LABELS.put(TrackItem.class, DocItemLabel.TRACK);
    DEFAULT_LABELS.put(TableItem.class, DocItemLabel.TABLE);
    DEFAULT_LABELS.put(KeyValueItem.class, DocItemLabel.KEY_VALUE_REGION);
    DEFAULT_LABELS.put(FormItem.class, DocItemLabel.FORM);
    DEFAULT_LABELS.put(FieldRegionItem.class, DocItemLabel.FIELD_REGION);
    DEFAULT_LABELS.put(FieldItem.class, DocItemLabel.FIELD_ITEM);
  }

  @Test
  void everyDocItemTypeDefaultsToItsLabel() throws Exception {
    assertThat(leafTypes(DocItem.class)).containsExactlyInAnyOrderElementsOf(DEFAULT_LABELS.keySet());

    for (var entry : DEFAULT_LABELS.entrySet()) {
      assertThat(build(builder(entry.getKey())).getLabel())
          .as(entry.getKey().getSimpleName())
          .isEqualTo(entry.getValue());
    }
  }

  @Test
  void builderKeepsTheLabelItIsGiven() {
    assertThat(SectionHeaderItem.builder().label(DocItemLabel.SECTION_HEADER).build().getLabel()).isEqualTo(DocItemLabel.SECTION_HEADER);
    assertThat(TextItem.builder().label(DocItemLabel.CHECKBOX_SELECTED).build().getLabel()).isEqualTo(DocItemLabel.CHECKBOX_SELECTED);
    assertThat(PictureItem.builder().label(DocItemLabel.CHART).build().getLabel()).isEqualTo(DocItemLabel.CHART);
    assertThat(TableItem.builder().label(DocItemLabel.DOCUMENT_INDEX).build().getLabel()).isEqualTo(DocItemLabel.DOCUMENT_INDEX);
    assertThat(TitleItem.builder().build().toBuilder().build().getLabel()).isEqualTo(DocItemLabel.TITLE);
  }

  @Test
  void builderRejectsANullLabel() throws Exception {
    for (Class<?> type : DEFAULT_LABELS.keySet()) {
      Object builder = builder(type);
      Method label = builder.getClass().getMethod("label", DocItemLabel.class);

      assertThatThrownBy(() -> invoke(label, builder, (Object) null))
          .as(type.getSimpleName())
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage("label is marked non-null but is null");
    }
  }

  @Test
  void floatingItemLabelsAreReadFromAndWrittenToTheJson() throws Exception {
    String json = """
        {"self_ref": "#/pictures/0", "label": "chart"}""";
    PictureItem chart = MAPPER.readValue(json, PictureItem.class);

    assertThat(chart.getLabel()).isEqualTo(DocItemLabel.CHART);
    assertThat(tree2(chart).get("label").asText()).isEqualTo("chart");
    assertThat(MAPPER3.readValue(json, PictureItem.class).getLabel()).isEqualTo(DocItemLabel.CHART);

    String index = """
        {"self_ref": "#/tables/0", "label": "document_index"}""";

    assertThat(MAPPER.readValue(index, TableItem.class).getLabel()).isEqualTo(DocItemLabel.DOCUMENT_INDEX);
    assertThat(MAPPER3.readValue(index, TableItem.class).getLabel()).isEqualTo(DocItemLabel.DOCUMENT_INDEX);
  }

  /**
   * A missing label takes the default label of the type, like in Python. A {@code null} label does
   * too, which is more lenient than Python, where {@code "label": null} is rejected.
   */
  @ParameterizedTest
  @ValueSource(classes = {
      PictureItem.class,
      TrackItem.class,
      TableItem.class,
      KeyValueItem.class,
      FormItem.class,
      FieldRegionItem.class,
      FieldItem.class
  })
  void missingOrNullLabelInTheJsonIsTheDefaultLabel(Class<? extends DocItem> type) throws Exception {
    DocItemLabel label = DEFAULT_LABELS.get(type);
    String missing = """
        {"self_ref": "#/items/0"}""";
    String nullLabel = """
        {"self_ref": "#/items/0", "label": null}""";

    for (String json : List.of(missing, nullLabel)) {
      DocItem item2 = MAPPER.readValue(json, type);
      DocItem item3 = MAPPER3.readValue(json, type);

      assertThat(item2.getLabel()).as(json).isEqualTo(label);
      assertThat(item3.getLabel()).as(json).isEqualTo(label);
      assertThat(tree2(item2).get("label").asText()).isEqualTo(label.name().toLowerCase(Locale.ROOT));
      assertThat(tree3(item3).get("label").asString()).isEqualTo(label.name().toLowerCase(Locale.ROOT));
    }
  }

  /** The label of a text item is its type id, so a text item has to carry its label in the JSON. */
  @ParameterizedTest
  @ValueSource(strings = {
      "",
      ", \"label\": null"
  })
  void textItemWithoutALabelIsRejected(String label) {
    String json = """
        {"texts": [{"self_ref": "#/texts/0", "orig": "a", "text": "a"%s}]}""".formatted(label);

    assertThatThrownBy(() -> MAPPER.readValue(json, DoclingDocument.class))
        .isInstanceOf(com.fasterxml.jackson.databind.exc.InvalidTypeIdException.class)
        .hasMessageContaining("missing type id property 'label'");
    assertThatThrownBy(() -> MAPPER3.readValue(json, DoclingDocument.class))
        .isInstanceOf(tools.jackson.databind.exc.InvalidTypeIdException.class)
        .hasMessageContaining("missing type id property 'label'");
  }

  @Test
  void interfacesAddNoJsonProperties() {
    PictureItem picture = PictureItem.builder().selfRef("#/pictures/0").build();
    FieldItem field = FieldItem.builder().selfRef("#/field_items/0").build();

    assertThat(tree2(picture).fieldNames()).toIterable().containsExactlyInAnyOrder("self_ref", "label");
    assertThat(tree2(field).fieldNames()).toIterable().containsExactlyInAnyOrder("self_ref", "label");
    assertThat(tree3(picture).propertyNames()).containsExactlyInAnyOrder("self_ref", "label");
    assertThat(tree3(field).propertyNames()).containsExactlyInAnyOrder("self_ref", "label");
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
    String unlabeled = """
        {"self_ref": "#/groups/4"}""";

    assertThat(MAPPER.readValue(list, GroupItem.class)).isExactlyInstanceOf(ListGroup.class);
    assertThat(MAPPER3.readValue(list, GroupItem.class)).isExactlyInstanceOf(ListGroup.class);
    assertThat(MAPPER.readValue(inline, GroupItem.class)).isExactlyInstanceOf(InlineGroup.class);
    assertThat(MAPPER3.readValue(inline, GroupItem.class)).isExactlyInstanceOf(InlineGroup.class);

    assertThat(MAPPER.readValue(section, GroupItem.class)).isExactlyInstanceOf(GroupItem.class);
    assertThat(MAPPER3.readValue(section, GroupItem.class)).isExactlyInstanceOf(GroupItem.class);

    // two differences from Python 2.108.0, which keep the JSON as it is:
    // - Python reads ordered_list as a ListGroup labeled list; here it stays a GroupItem labeled ordered_list
    // - Python reads a group without a label as a ListGroup labeled list; here it stays a GroupItem without a label
    for (GroupItem group : List.of(MAPPER.readValue(ordered, GroupItem.class), MAPPER3.readValue(ordered, GroupItem.class))) {
      assertThat(group)
          .isExactlyInstanceOf(GroupItem.class)
          .extracting(GroupItem::getLabel)
          .isEqualTo(GroupLabel.ORDERED_LIST);
    }

    for (GroupItem group : List.of(MAPPER.readValue(unlabeled, GroupItem.class), MAPPER3.readValue(unlabeled, GroupItem.class))) {
      assertThat(group)
          .isExactlyInstanceOf(GroupItem.class)
          .extracting(GroupItem::getLabel)
          .isNull();
    }

    // the JSON is the same as for a plain GroupItem with that label
    for (String json : List.of(list, inline, ordered, section, unlabeled)) {
      assertThat(tree2(MAPPER.readValue(json, GroupItem.class))).isEqualTo(MAPPER.readTree(json));
      assertThat(tree3(MAPPER3.readValue(json, GroupItem.class))).isEqualTo(MAPPER3.readTree(json));
    }
  }

  @Test
  void listAndInlineGroupsDefaultToTheirLabel() {
    assertThat(ListGroup.builder().build().getLabel()).isEqualTo(GroupLabel.LIST);
    assertThat(InlineGroup.builder().selfRef("#/groups/0").build().getLabel()).isEqualTo(GroupLabel.INLINE);
    assertThat(ListGroup.builder().selfRef("#/groups/0").build().toBuilder().name("items").build())
        .isExactlyInstanceOf(ListGroup.class)
        .extracting(GroupItem::getLabel)
        .isEqualTo(GroupLabel.LIST);

    // a GroupItem built with a label stays a GroupItem
    assertThat(GroupItem.builder().label(GroupLabel.LIST).build())
        .isExactlyInstanceOf(GroupItem.class)
        .extracting(GroupItem::getLabel)
        .isEqualTo(GroupLabel.LIST);
  }

  @Test
  void listAndInlineGroupsRejectAnotherLabel() {
    assertThatThrownBy(() -> ListGroup.builder().label(GroupLabel.INLINE))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The label of a ListGroup must be LIST, not INLINE");
    assertThatThrownBy(() -> InlineGroup.builder().label(GroupLabel.LIST))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The label of an InlineGroup must be INLINE, not LIST");
    assertThatThrownBy(() -> ListGroup.builder().label(null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The label of a ListGroup must be LIST, not null");

    ListGroup list = ListGroup.builder().selfRef("#/groups/0").build();
    InlineGroup inline = InlineGroup.builder().selfRef("#/groups/1").build();

    assertThatThrownBy(() -> list.toBuilder().label(GroupLabel.ORDERED_LIST))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The label of a ListGroup must be LIST, not ORDERED_LIST");
    assertThatThrownBy(() -> inline.toBuilder().label(GroupLabel.SECTION))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The label of an InlineGroup must be INLINE, not SECTION");
    assertThat(list.toBuilder().label(GroupLabel.LIST).build())
        .isExactlyInstanceOf(ListGroup.class)
        .extracting(GroupItem::getLabel)
        .isEqualTo(GroupLabel.LIST);

    // a plain GroupItem takes any label
    assertThat(GroupItem.builder().label(GroupLabel.INLINE).build().getLabel()).isEqualTo(GroupLabel.INLINE);
  }

  @Test
  void listAndInlineGroupsKeepTheirTypeInARoundTrip() throws Exception {
    for (GroupItem group : List.of(ListGroup.builder().selfRef("#/groups/0").name("list").build(), InlineGroup.builder().selfRef("#/groups/1").name("inline").build())) {
      GroupItem group2 = MAPPER.readValue(MAPPER.writeValueAsString(group), GroupItem.class);
      GroupItem group3 = MAPPER3.readValue(MAPPER3.writeValueAsString(group), GroupItem.class);

      assertThat(group2)
          .isExactlyInstanceOf(group.getClass())
          .usingRecursiveComparison()
          .isEqualTo(group);
      assertThat(group3)
          .isExactlyInstanceOf(group.getClass())
          .usingRecursiveComparison()
          .isEqualTo(group);
    }
  }

  @Test
  void metaClassesFormTheChainOfPython() throws Exception {
    PictureMeta picture = PictureMeta.builder()
        .summary(SummaryMetaField.builder().text("a chart").build())
        .description(DoclingDocument.DescriptionMetaField.builder().text("bars").build())
        .build();

    assertThat(picture)
        .isInstanceOf(FloatingMeta.class)
        .isInstanceOf(BaseMeta.class)
        .extracting(meta -> meta.getSummary().getText(), meta -> meta.getDescription().getText())
        .containsExactly("a chart", "bars");
    assertThat(picture.toBuilder().build())
        .usingRecursiveComparison()
        .isEqualTo(picture);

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

  private static Object builder(Class<?> type) throws ReflectiveOperationException {
    return type.getMethod("builder").invoke(null);
  }

  private static DocItem build(Object builder) throws ReflectiveOperationException {
    return (DocItem) invoke(builder.getClass().getMethod("build"), builder);
  }

  /** Invokes the method and throws what it throws, instead of an {@link InvocationTargetException}. */
  private static Object invoke(Method method, Object target, Object... args) throws ReflectiveOperationException {
    try {
      return method.invoke(target, args);
    }
    catch (InvocationTargetException e) {
      if (e.getCause() instanceof RuntimeException cause) {
        throw cause;
      }

      throw e;
    }
  }

  private static JsonNode tree2(Object value) {
    return MAPPER.valueToTree(value);
  }

  private static tools.jackson.databind.JsonNode tree3(Object value) {
    return MAPPER3.valueToTree(value);
  }

  private static List<Class<?>> leafTypes(Class<?> type) {
    List<Class<?>> permitted = type.isSealed() ? permittedLeafTypes(type) : List.of();

    if (type.isInterface() || Modifier.isAbstract(type.getModifiers())) {
      return permitted;
    }

    // a concrete class is a node type of its own, even when it is sealed
    return Stream.concat(Stream.of(type), permitted.stream()).toList();
  }

  private static List<Class<?>> permittedLeafTypes(Class<?> type) {
    return Arrays.stream(type.getPermittedSubclasses())
        .flatMap(subclass -> leafTypes(subclass).stream())
        .distinct()
        .toList();
  }
}
