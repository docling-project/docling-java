package ai.docling.core;

import java.math.BigInteger;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonSubTypes.Type;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.Nulls;

/**
 * Represents a document processed by the Docling service with its structure,
 * content, and metadata.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
@lombok.extern.jackson.Jacksonized
@lombok.Builder(toBuilder = true)
@lombok.Getter
@lombok.ToString
public class DoclingDocument {

  @JsonProperty("schema_name")
  @Nullable
  private String schemaName;

  @JsonProperty("version")
  @Nullable
  private String version;

  @JsonProperty("name")
  private String name;

  @JsonProperty("origin")
  @Nullable
  private DocumentOrigin origin;

  @JsonProperty("body")
  private GroupItem body;

  @JsonProperty("furniture")
  @Nullable
  private GroupItem furniture;

  @JsonProperty("groups")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular
  private List<GroupItem> groups;

  @JsonProperty("texts")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular
  private List<BaseTextItem> texts;

  @JsonProperty("pictures")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular
  private List<PictureItem> pictures;

  @JsonProperty("tracks")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular
  private List<TrackItem> tracks;

  @JsonProperty("tables")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular
  private List<TableItem> tables;

  @JsonProperty("key_value_items")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular
  private List<KeyValueItem> keyValueItems;

  @JsonProperty("form_items")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular
  private List<FormItem> formItems;

  @JsonProperty("field_regions")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular
  private List<FieldRegionItem> fieldRegions;

  @JsonProperty("field_items")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular
  private List<FieldItem> fieldItems;

  @JsonProperty("pages")
  @lombok.Singular
  private Map<String, PageItem> pages;

  @JsonIgnore
  @lombok.ToString.Exclude
  @lombok.Getter(value = lombok.AccessLevel.PRIVATE, lazy = true)
  private final String cachedMarkdown = MarkdownSerializer.toMarkdown(this);

  @JsonIgnore
  @lombok.ToString.Exclude
  @lombok.Getter(value = lombok.AccessLevel.PRIVATE, lazy = true)
  private final String cachedText = MarkdownSerializer.toText(this);

  /**
   * Exports the document to Markdown, like {@code DoclingDocument.export_to_markdown()} with its
   * default arguments in Python docling-core 2.108.0.
   * <p>
   * Only the default export is supported: all body content, pictures as {@code <!-- image -->}
   * placeholders, no page breaks and no text wrapping. Custom meta fields (for example
   * {@code docling_legacy__misc}) and the language, entities and code meta fields are not rendered.
   * <p>
   * The document is treated as Docling's immutable result; the export is computed on the first call
   * and cached.
   *
   * @return the document as Markdown
   */
  public String toMarkdown() {
    return getCachedMarkdown();
  }

  /**
   * Exports the document to plain text, like {@code DoclingDocument.export_to_text()} with its
   * default arguments in Python docling-core 2.108.0: the Markdown export without escaping, heading
   * markers, text formatting, hyperlinks, code fences or picture placeholders.
   * <p>
   * The document is treated as Docling's immutable result; the export is computed on the first call
   * and cached.
   *
   * @return the document as plain text
   */
  public String toText() {
    return getCachedText();
  }

  private static String labelName(@Nullable DocItemLabel label, String fallback) {
    return (label != null) ? label.name().toLowerCase(Locale.ROOT) : fallback;
  }

  // Inner classes for nested types

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class DocumentOrigin {
    @JsonProperty("mimetype")
    private String mimetype;

    @JsonProperty("binary_hash")
    private BigInteger binaryHash;

    @JsonProperty("filename")
    private String filename;

    @JsonProperty("uri")
    @Nullable
    private String uri;

    public static class Builder {
    }
  }

  public enum ContentLayer {
    @JsonProperty("body")
    BODY,
    @JsonProperty("furniture")
    FURNITURE,
    @JsonProperty("background")
    BACKGROUND,
    @JsonProperty("invisible")
    INVISIBLE,
    @JsonProperty("notes")
    NOTES
  }

  public enum GroupLabel {
    @JsonProperty("unspecified")
    UNSPECIFIED,
    @JsonProperty("list")
    LIST,
    @JsonProperty("ordered_list")
    ORDERED_LIST,
    @JsonProperty("chapter")
    CHAPTER,
    @JsonProperty("section")
    SECTION,
    @JsonProperty("sheet")
    SHEET,
    @JsonProperty("slide")
    SLIDE,
    @JsonProperty("form_area")
    FORM_AREA,
    @JsonProperty("key_value_area")
    KEY_VALUE_AREA,
    @JsonProperty("comment_section")
    COMMENT_SECTION,
    @JsonProperty("inline")
    INLINE,
    @JsonProperty("picture_area")
    PICTURE_AREA
  }

  /**
   * A group of nodes, like {@code GroupItem} in Python docling-core. Groups labelled {@code list}
   * and {@code inline} are read as the subclasses {@link ListGroup} and {@link InlineGroup}, like
   * Python's {@code ListGroup} and {@code InlineGroup}; any other label gives a plain
   * {@code GroupItem}.
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "label", visible = true, defaultImpl = GroupItem.class)
  @JsonSubTypes({
      @Type(value = ListGroup.class, name = "list"),
      @Type(value = InlineGroup.class, name = "inline")
  })
  @lombok.extern.jackson.Jacksonized
  @lombok.experimental.SuperBuilder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static sealed class GroupItem implements NodeItem permits ListGroup, InlineGroup {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private BaseMeta meta;

    @JsonProperty("name")
    @Nullable
    private String name;

    @JsonProperty("label")
    private GroupLabel label;
  }

  /**
   * A list of items, like {@code ListGroup} in Python docling-core. The label is always
   * {@link GroupLabel#LIST}.
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.experimental.SuperBuilder(toBuilder = true)
  @lombok.ToString(callSuper = true)
  public static final class ListGroup extends GroupItem {
    /**
     * Builder for {@link ListGroup}.
     *
     * <p>The {@code selfRef}, {@code parent}, {@code child}, {@code children}, {@code clearChildren}, {@code contentLayer}, {@code meta}, {@code name} and {@code label} mutators
     * are redeclared here (delegating to the base builder) so that they
     * are members of this concrete builder type rather than being inherited only from {@link GroupItem.Builder}. This
     * keeps fluent calls such as {@code ListGroup.builder().selfRef(...)} resolvable under GraalVM
     * native image {@code --link-at-build-time}, where a virtual call whose declared owner is this
     * subtype must be found on the subtype itself.
     */
    public abstract static class Builder<C extends ListGroup, B extends Builder<C, B>> extends GroupItem.Builder<C, B> {
      protected Builder() {
        label(GroupLabel.LIST);
      }

      @Override
      public B selfRef(final String selfRef) {
        return super.selfRef(selfRef);
      }

      @Override
      public B parent(@Nullable final RefItem parent) {
        return super.parent(parent);
      }

      @Override
      public B child(final RefItem child) {
        return super.child(child);
      }

      @Override
      public B children(final java.util.Collection<? extends RefItem> children) {
        return super.children(children);
      }

      @Override
      public B clearChildren() {
        return super.clearChildren();
      }

      @Override
      public B contentLayer(final ContentLayer contentLayer) {
        return super.contentLayer(contentLayer);
      }

      @Override
      public B meta(@Nullable final BaseMeta meta) {
        return super.meta(meta);
      }

      @Override
      public B name(@Nullable final String name) {
        return super.name(name);
      }

      @Override
      public B label(final GroupLabel label) {
        return super.label(label);
      }
    }
  }

  /**
   * A group of items that are rendered inline, like {@code InlineGroup} in Python docling-core. The
   * label is always {@link GroupLabel#INLINE}.
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.experimental.SuperBuilder(toBuilder = true)
  @lombok.ToString(callSuper = true)
  public static final class InlineGroup extends GroupItem {
    /**
     * Builder for {@link InlineGroup}.
     *
     * <p>The {@code selfRef}, {@code parent}, {@code child}, {@code children}, {@code clearChildren}, {@code contentLayer}, {@code meta}, {@code name} and {@code label} mutators
     * are redeclared here (delegating to the base builder) so that they
     * are members of this concrete builder type rather than being inherited only from {@link GroupItem.Builder}. This
     * keeps fluent calls such as {@code InlineGroup.builder().selfRef(...)} resolvable under GraalVM
     * native image {@code --link-at-build-time}, where a virtual call whose declared owner is this
     * subtype must be found on the subtype itself.
     */
    public abstract static class Builder<C extends InlineGroup, B extends Builder<C, B>> extends GroupItem.Builder<C, B> {
      protected Builder() {
        label(GroupLabel.INLINE);
      }

      @Override
      public B selfRef(final String selfRef) {
        return super.selfRef(selfRef);
      }

      @Override
      public B parent(@Nullable final RefItem parent) {
        return super.parent(parent);
      }

      @Override
      public B child(final RefItem child) {
        return super.child(child);
      }

      @Override
      public B children(final java.util.Collection<? extends RefItem> children) {
        return super.children(children);
      }

      @Override
      public B clearChildren() {
        return super.clearChildren();
      }

      @Override
      public B contentLayer(final ContentLayer contentLayer) {
        return super.contentLayer(contentLayer);
      }

      @Override
      public B meta(@Nullable final BaseMeta meta) {
        return super.meta(meta);
      }

      @Override
      public B name(@Nullable final String name) {
        return super.name(name);
      }

      @Override
      public B label(final GroupLabel label) {
        return super.label(label);
      }
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class RefItem {
    @JsonProperty("$ref")
    private String ref;

    public static class Builder {
    }
  }

  /**
   * Fine-granular reference item that captures an optional character span range alongside a JSON
   * pointer reference. The {@code range} field serializes as a 2-element JSON integer array
   * {@code [start, end]} to match the Python {@code tuple[int, int]} wire format.
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class FineRef {
    @JsonProperty("$ref")
    private String ref;

    /**
     * Optional character span as a 2-element JSON array {@code [start_inclusive, end_exclusive]},
     * matching the Python {@code Optional[tuple[int, int]]} wire format.
     */
    @JsonProperty("range")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("range")
    private List<Integer> range;

    public static class Builder {
    }
  }

  /**
   * Source metadata for a cue extracted from a media track (audio, video, subtitles, etc.).
   * Serialized as a flat JSON object with a {@code "kind": "track"} discriminator field.
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class TrackSource implements SourceType {
    @JsonProperty("kind")
    @lombok.Builder.Default
    private String kind = "track";

    @JsonProperty("start_time")
    private Double startTime;

    @JsonProperty("end_time")
    private Double endTime;

    @JsonProperty("identifier")
    @Nullable
    private String identifier;

    @JsonProperty("voice")
    @Nullable
    private String voice;

    public static class Builder {
      /**
       * Guards the {@code kind} discriminator: it is fixed to {@code "track"} and may not be set to
       * any other value. The constant default declared on {@link TrackSource} is always used, so an
       * unsupported discriminator can never be built or serialized.
       */
      @JsonProperty("kind")
      public Builder kind(String kind) {
        if ((kind != null) && !"track".equals(kind)) {
          throw new IllegalArgumentException("TrackSource.kind must be \"track\" but was: " + kind);
        }

        return this;
      }
    }
  }

  /**
   * Detected human language of a document node, expressed as a BCP 47 code (e.g. {@code "en"}).
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class LanguageMetaField {
    @JsonProperty("confidence")
    @Nullable
    private Double confidence;

    @JsonProperty("created_by")
    @Nullable
    private String createdBy;

    @JsonProperty("code")
    private String code;

    public static class Builder {
    }
  }

  /**
   * A named entity mention extracted from text, carrying the entity text, an optional type label,
   * and an optional character span as a 2-element JSON array {@code [start, end]}.
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class EntityMention {
    @JsonProperty("confidence")
    @Nullable
    private Double confidence;

    @JsonProperty("created_by")
    @Nullable
    private String createdBy;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    @JsonProperty("orig")
    @Nullable
    private String orig;

    @JsonProperty("label")
    @Nullable
    private String label;

    /**
     * Character span as a 2-element JSON array {@code [start, end]} (0-indexed,
     * end-exclusive), matching the Python {@code CharSpan = tuple[int, int]} wire format.
     */
    @JsonProperty("charspan")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("charspan")
    private List<Integer> charspan;

    public static class Builder {
    }
  }

  /**
   * Container for named entity mentions associated with a document node.
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class EntitiesMetaField {
    @JsonProperty("mentions")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<EntityMention> mentions;

    public static class Builder {
    }
  }

  /**
   * Container for salient keyword or keyphrase metadata associated with a document node.
   * Values are order-preserving and deduplicated.
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class KeywordsMetaField {
    @JsonProperty("values")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("value")
    private List<String> values;

    /**
     * Returns the keyword values order-preserving and deduplicated, upholding the same uniqueness
     * invariant as the Python {@code UniqueList} source model.
     */
    public List<String> getValues() {
      return (values == null) ? List.of() : List.copyOf(new java.util.LinkedHashSet<>(values));
    }

    public static class Builder {
    }
  }

  /**
   * Container for higher-level subject category or thematic label metadata associated with a
   * document node. Values are order-preserving and deduplicated.
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class TopicsMetaField {
    @JsonProperty("values")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("value")
    private List<String> values;

    /**
     * Returns the topic values order-preserving and deduplicated, upholding the same uniqueness
     * invariant as the Python {@code UniqueList} source model.
     */
    public List<String> getValues() {
      return (values == null) ? List.of() : List.copyOf(new java.util.LinkedHashSet<>(values));
    }

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.experimental.SuperBuilder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class BaseMeta {
    @JsonProperty("summary")
    @Nullable
    private SummaryMetaField summary;

    @JsonProperty("language")
    @Nullable
    private LanguageMetaField language;

    @JsonProperty("entities")
    @Nullable
    private EntitiesMetaField entities;

    @JsonProperty("keywords")
    @Nullable
    private KeywordsMetaField keywords;

    @JsonProperty("topics")
    @Nullable
    private TopicsMetaField topics;
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class SummaryMetaField {
    @JsonProperty("confidence")
    @Nullable
    private Double confidence;

    @JsonProperty("created_by")
    @Nullable
    private String createdBy;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    public static class Builder {
    }
  }

  @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "kind", visible = true)
  @JsonSubTypes({
      @Type(value = TrackSource.class, name = "track")
  })
  public sealed interface SourceType permits TrackSource {
  }

  public enum DocItemLabel {
    @JsonProperty("caption")
    CAPTION,
    @JsonProperty("chart")
    CHART,
    @JsonProperty("checkbox_selected")
    CHECKBOX_SELECTED,
    @JsonProperty("checkbox_unselected")
    CHECKBOX_UNSELECTED,
    @JsonProperty("code")
    CODE,
    @JsonProperty("document_index")
    DOCUMENT_INDEX,
    @JsonProperty("empty_value")
    EMPTY_VALUE,
    @JsonProperty("footnote")
    FOOTNOTE,
    @JsonProperty("form")
    FORM,
    @JsonProperty("formula")
    FORMULA,
    @JsonProperty("grading_scale")
    GRADING_SCALE,
    @JsonProperty("handwritten_text")
    HANDWRITTEN_TEXT,
    @JsonProperty("key_value_region")
    KEY_VALUE_REGION,
    @JsonProperty("list_item")
    LIST_ITEM,
    @JsonProperty("page_footer")
    PAGE_FOOTER,
    @JsonProperty("page_header")
    PAGE_HEADER,
    @JsonProperty("paragraph")
    PARAGRAPH,
    @JsonProperty("picture")
    PICTURE,
    @JsonProperty("reference")
    REFERENCE,
    @JsonProperty("section_header")
    SECTION_HEADER,
    @JsonProperty("table")
    TABLE,
    @JsonProperty("text")
    TEXT,
    @JsonProperty("title")
    TITLE,
    @JsonProperty("field_region")
    FIELD_REGION,
    @JsonProperty("field_heading")
    FIELD_HEADING,
    @JsonProperty("field_item")
    FIELD_ITEM,
    @JsonProperty("field_key")
    FIELD_KEY,
    @JsonProperty("field_value")
    FIELD_VALUE,
    @JsonProperty("field_hint")
    FIELD_HINT,
    @JsonProperty("marker")
    MARKER,
    @JsonProperty("track")
    TRACK
  }

  public enum Orientation {
    @JsonProperty("rot_0")
    ROT_0,
    @JsonProperty("rot_90")
    ROT_90,
    @JsonProperty("rot_180")
    ROT_180,
    @JsonProperty("rot_270")
    ROT_270
  }

  /**
   * A node of the document tree, like {@code NodeItem} in Python docling-core: the fields that
   * groups and all document items share. The interfaces are sealed, so that code walking the tree
   * handles a known set of node types.
   */
  public sealed interface NodeItem permits GroupItem, DocItem {

    /** {@code self_ref}: the JSON pointer of this node, for example {@code #/texts/3}. */
    String getSelfRef();

    /** {@code parent}: the reference to the parent node, or {@code null} for a root. */
    @Nullable
    RefItem getParent();

    /** {@code children}: the references to the child nodes, in document order. */
    List<RefItem> getChildren();

    /** {@code content_layer}: the content layer of this node. */
    ContentLayer getContentLayer();

    /** {@code meta}: the meta fields of this node, if any. */
    @Nullable
    BaseMeta getMeta();
  }

  /**
   * A node that carries content, like {@code DocItem} in Python docling-core.
   * <p>
   * Like in Python, every document item has a label of type {@link DocItemLabel}.
   */
  public sealed interface DocItem extends NodeItem permits BaseTextItem, FloatingItem, FieldRegionItem, FieldItem {

    /** {@code prov}: where the item appears on the pages of the source document. */
    List<ProvenanceItem> getProv();

    /** {@code source}: the sources of the item, for example the tracks of a video. */
    List<SourceType> getSource();

    /** {@code comments}: the references to the comments on this item. */
    List<FineRef> getComments();

    /**
     * {@code label}: the label of the item. It is never {@code null}: an item built without a label
     * has the default label of its type, and so has an item read from JSON without a label, except
     * for a text item, whose label is its type id and has to be in the JSON.
     */
    DocItemLabel getLabel();

    /**
     * {@code label}: the label as in the JSON, for example {@code "section_header"}. Falls back to
     * the default label of the item type, like the Python class does, when the label is not set.
     *
     * @return the name of the label
     * @deprecated use {@link #getLabel()}, which returns the {@link DocItemLabel}
     */
    @Deprecated(since = "0.7.4")
    String labelName();
  }

  /**
   * A document item that can have captions, references and footnotes, like {@code FloatingItem} in
   * Python docling-core.
   */
  public sealed interface FloatingItem extends DocItem permits PictureItem, TrackItem, TableItem, KeyValueItem, FormItem, CodeItem {

    /** {@code captions}: the references to the captions of the item. */
    List<RefItem> getCaptions();

    /** {@code references}: the references to the items that refer to this one. */
    List<RefItem> getReferences();

    /** {@code footnotes}: the references to the footnotes of the item. */
    List<RefItem> getFootnotes();

    /** {@code image}: the image of the item, if any. */
    @Nullable
    ImageRef getImage();

    /** {@code meta}: the meta fields of the item, if any. */
    @Override
    @Nullable
    FloatingMeta getMeta();
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "label", visible = true)
  @JsonSubTypes({
      @Type(value = TitleItem.class, name = "title"),
      @Type(value = SectionHeaderItem.class, name = "section_header"),
      @Type(value = ListItem.class, name = "list_item"),
      @Type(value = CodeItem.class, name = "code"),
      @Type(value = FormulaItem.class, name = "formula"),
      @Type(value = FieldHeadingItem.class, name = "field_heading"),
      @Type(value = FieldValueItem.class, name = "field_value"),
      @Type(value = TextItem.class, name = "text"),
      @Type(value = TextItem.class, name = "paragraph"),
      @Type(value = TextItem.class, name = "caption"),
      @Type(value = TextItem.class, name = "footnote"),
      @Type(value = TextItem.class, name = "page_header"),
      @Type(value = TextItem.class, name = "page_footer"),
      @Type(value = TextItem.class, name = "reference"),
      @Type(value = TextItem.class, name = "checkbox_selected"),
      @Type(value = TextItem.class, name = "checkbox_unselected"),
      @Type(value = TextItem.class, name = "empty_value"),
      @Type(value = TextItem.class, name = "field_key"),
      @Type(value = TextItem.class, name = "field_hint"),
      @Type(value = TextItem.class, name = "marker"),
      @Type(value = TextItem.class, name = "handwritten_text")
  })
  public sealed interface BaseTextItem extends DocItem
      permits TitleItem, SectionHeaderItem, FieldHeadingItem, FieldValueItem, ListItem, CodeItem, FormulaItem, TextItem {

    /** {@code orig}: the original text, as in the source document. */
    String getOrig();

    /** {@code text}: the text, after normalization. */
    String getText();

    /** {@code formatting}: the text formatting, if any. */
    @Nullable
    Formatting getFormatting();

    /** {@code hyperlink}: the hyperlink the text points to, if any. */
    @Nullable
    String getHyperlink();
  }

  public enum Script {
    @JsonProperty("baseline")
    BASELINE,
    @JsonProperty("sub")
    SUB,
    @JsonProperty("super")
    SUPER
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class Formatting {
    @JsonProperty("bold")
    private boolean bold;

    @JsonProperty("italic")
    private boolean italic;

    @JsonProperty("underline")
    private boolean underline;

    @JsonProperty("strikethrough")
    private boolean strikethrough;

    @JsonProperty("script")
    private Script script;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class TitleItem implements BaseTextItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private BaseMeta meta;

    @JsonProperty("label")
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.TITLE;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("orig")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String orig;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    @JsonProperty("formatting")
    @Nullable
    private Formatting formatting;

    @JsonProperty("hyperlink")
    @Nullable
    private String hyperlink;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "title");
    }

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class SectionHeaderItem implements BaseTextItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private BaseMeta meta;

    @JsonProperty("label")
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.SECTION_HEADER;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("orig")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String orig;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    @JsonProperty("formatting")
    @Nullable
    private Formatting formatting;

    @JsonProperty("hyperlink")
    @Nullable
    private String hyperlink;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @JsonProperty("level")
    private Integer level;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "section_header");
    }

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class FieldHeadingItem implements BaseTextItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private BaseMeta meta;

    @JsonProperty("label")
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.FIELD_HEADING;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("orig")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String orig;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    @JsonProperty("formatting")
    @Nullable
    private Formatting formatting;

    @JsonProperty("hyperlink")
    @Nullable
    private String hyperlink;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @JsonProperty("level")
    private Integer level;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "field_heading");
    }

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class ListItem implements BaseTextItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private BaseMeta meta;

    @JsonProperty("label")
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.LIST_ITEM;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("orig")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String orig;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    @JsonProperty("formatting")
    @Nullable
    private Formatting formatting;

    @JsonProperty("hyperlink")
    @Nullable
    private String hyperlink;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @JsonProperty("enumerated")
    private boolean enumerated;

    @JsonProperty("marker")
    @Nullable
    private String marker;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "list_item");
    }

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class CodeItem implements BaseTextItem, FloatingItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private FloatingMeta meta;

    @JsonProperty("label")
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.CODE;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("orig")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String orig;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    @JsonProperty("formatting")
    @Nullable
    private Formatting formatting;

    @JsonProperty("hyperlink")
    @Nullable
    private String hyperlink;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @JsonProperty("captions")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> captions;

    @JsonProperty("references")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> references;

    @JsonProperty("footnotes")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> footnotes;

    @JsonProperty("image")
    @Nullable
    private ImageRef image;

    @JsonProperty("code_language")
    @Nullable
    private String codeLanguage;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "code");
    }

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class FormulaItem implements BaseTextItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private BaseMeta meta;

    @JsonProperty("label")
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.FORMULA;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("orig")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String orig;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    @JsonProperty("formatting")
    @Nullable
    private Formatting formatting;

    @JsonProperty("hyperlink")
    @Nullable
    private String hyperlink;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "formula");
    }

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class TextItem implements BaseTextItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private BaseMeta meta;

    @JsonProperty("label")
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.TEXT;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("orig")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String orig;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    @JsonProperty("formatting")
    @Nullable
    private Formatting formatting;

    @JsonProperty("hyperlink")
    @Nullable
    private String hyperlink;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "text");
    }

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class FieldValueItem implements BaseTextItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private BaseMeta meta;

    @JsonProperty("label")
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.FIELD_VALUE;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("orig")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String orig;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    @JsonProperty("formatting")
    @Nullable
    private Formatting formatting;

    @JsonProperty("hyperlink")
    @Nullable
    private String hyperlink;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @JsonProperty("kind")
    @Nullable
    private String kind;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "field_value");
    }

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class PictureItem implements FloatingItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private PictureMeta meta;

    @JsonProperty("label")
    @JsonSetter(nulls = Nulls.SKIP)
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.PICTURE;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("captions")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> captions;

    @JsonProperty("references")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> references;

    @JsonProperty("footnotes")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> footnotes;

    @JsonProperty("image")
    @Nullable
    private ImageRef image;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @JsonProperty("annotations")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<Map<String, Object>> annotations;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "picture");
    }

    public static class Builder {
    }
  }

  /** A time-aligned media transcript whose children are its cues. */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class TrackItem implements FloatingItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private FloatingMeta meta;

    @JsonProperty("label")
    @JsonSetter(nulls = Nulls.SKIP)
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.TRACK;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("captions")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> captions;

    @JsonProperty("references")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> references;

    @JsonProperty("footnotes")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> footnotes;

    @JsonProperty("image")
    @Nullable
    private ImageRef image;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @JsonProperty("audio")
    @Nullable
    private MediaRef audio;

    @JsonProperty("video")
    @Nullable
    private MediaRef video;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "track");
    }

    /** Builds a track. */
    public static class Builder {
    }
  }

  /** A reference to an audio or video recording. */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class MediaRef {
    @JsonProperty("mimetype")
    private String mimetype;

    @JsonProperty("uri")
    private String uri;

    /** Builds a media reference. */
    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.experimental.SuperBuilder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString(callSuper = true)
  public static class PictureMeta extends FloatingMeta {
    @JsonProperty("classification")
    @Nullable
    private PictureClassificationMetaField classification;

    @JsonProperty("molecule")
    @Nullable
    private MoleculeMetaField molecule;

    @JsonProperty("tabular_chart")
    @Nullable
    private TabularChartMetaField tabularChart;

    @JsonProperty("code")
    @Nullable
    private CodeMetaField code;

    /**
     * Builder for {@link PictureMeta}.
     *
     * <p>The {@code summary}, {@code language}, {@code entities}, {@code keywords}, {@code topics} and {@code description} mutators are redeclared here (delegating to the base
     * builder) so that they
     * are members of this concrete builder type rather than being inherited only from {@link FloatingMeta.Builder}. This
     * keeps fluent calls such as {@code PictureMeta.builder().summary(...)} resolvable under GraalVM
     * native image {@code --link-at-build-time}, where a virtual call whose declared owner is this
     * subtype must be found on the subtype itself.
     */
    public abstract static class Builder<C extends PictureMeta, B extends Builder<C, B>> extends FloatingMeta.Builder<C, B> {
      @Override
      public B summary(@Nullable final SummaryMetaField summary) {
        return super.summary(summary);
      }

      @Override
      public B language(@Nullable final LanguageMetaField language) {
        return super.language(language);
      }

      @Override
      public B entities(@Nullable final EntitiesMetaField entities) {
        return super.entities(entities);
      }

      @Override
      public B keywords(@Nullable final KeywordsMetaField keywords) {
        return super.keywords(keywords);
      }

      @Override
      public B topics(@Nullable final TopicsMetaField topics) {
        return super.topics(topics);
      }

      @Override
      public B description(@Nullable final DescriptionMetaField description) {
        return super.description(description);
      }
    }
  }

  /**
   * Source-code representation associated with a picture node (e.g. the code that renders a chart
   * or diagram). Corresponds to the Python {@code CodeMetaField}; {@code language} is carried as a
   * raw string to mirror the lenient handling of {@code code_language} elsewhere in the model.
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class CodeMetaField {
    @JsonProperty("confidence")
    @Nullable
    private Double confidence;

    @JsonProperty("created_by")
    @Nullable
    private String createdBy;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    @JsonProperty("language")
    @Nullable
    private String language;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class DescriptionMetaField {
    @JsonProperty("confidence")
    @Nullable
    private Double confidence;

    @JsonProperty("created_by")
    @Nullable
    private String createdBy;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class PictureClassificationMetaField {
    @JsonProperty("predictions")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<PictureClassificationPrediction> predictions;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class PictureClassificationPrediction {
    @JsonProperty("confidence")
    @Nullable
    private Double confidence;

    @JsonProperty("created_by")
    @Nullable
    private String createdBy;

    @JsonProperty("class_name")
    private String className;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class MoleculeMetaField {
    @JsonProperty("confidence")
    @Nullable
    private Double confidence;

    @JsonProperty("created_by")
    @Nullable
    private String createdBy;

    @JsonProperty("smi")
    private String smi;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class TabularChartMetaField {
    @JsonProperty("confidence")
    @Nullable
    private Double confidence;

    @JsonProperty("created_by")
    @Nullable
    private String createdBy;

    @JsonProperty("title")
    @Nullable
    private String title;

    @JsonProperty("chart_data")
    private TableData chartData;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class ProvenanceItem {
    @JsonProperty("page_no")
    private Integer pageNo;

    @JsonProperty("bbox")
    private BoundingBox bbox;

    @JsonProperty("charspan")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("charspan")
    private List<Integer> charspan;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class BoundingBox {
    @JsonProperty("l")
    private Double l;

    @JsonProperty("t")
    private Double t;

    @JsonProperty("r")
    private Double r;

    @JsonProperty("b")
    private Double b;

    @JsonProperty("coord_origin")
    @Nullable
    private String coordOrigin;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class ImageRef {
    @JsonProperty("mimetype")
    private String mimetype;

    @JsonProperty("dpi")
    private Integer dpi;

    @JsonProperty("size")
    private Size size;

    @JsonProperty("uri")
    private String uri;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class Size {
    @JsonProperty("width")
    private Double width;

    @JsonProperty("height")
    private Double height;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class TableItem implements FloatingItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private FloatingMeta meta;

    @JsonProperty("label")
    @JsonSetter(nulls = Nulls.SKIP)
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.TABLE;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("captions")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> captions;

    @JsonProperty("references")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> references;

    @JsonProperty("footnotes")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> footnotes;

    @JsonProperty("image")
    @Nullable
    private ImageRef image;

    @JsonProperty("data")
    private TableData data;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @JsonProperty("annotations")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<Map<String, Object>> annotations;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "table");
    }

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.experimental.SuperBuilder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString(callSuper = true)
  public static class FloatingMeta extends BaseMeta {
    @JsonProperty("description")
    @Nullable
    private DescriptionMetaField description;

    /**
     * Builder for {@link FloatingMeta}.
     *
     * <p>The {@code summary}, {@code language}, {@code entities}, {@code keywords} and {@code topics} mutators are redeclared here (delegating to the base builder) so that they
     * are members of this concrete builder type rather than being inherited only from {@link BaseMeta.Builder}. This
     * keeps fluent calls such as {@code FloatingMeta.builder().summary(...)} resolvable under GraalVM
     * native image {@code --link-at-build-time}, where a virtual call whose declared owner is this
     * subtype must be found on the subtype itself.
     */
    public abstract static class Builder<C extends FloatingMeta, B extends Builder<C, B>> extends BaseMeta.Builder<C, B> {
      @Override
      public B summary(@Nullable final SummaryMetaField summary) {
        return super.summary(summary);
      }

      @Override
      public B language(@Nullable final LanguageMetaField language) {
        return super.language(language);
      }

      @Override
      public B entities(@Nullable final EntitiesMetaField entities) {
        return super.entities(entities);
      }

      @Override
      public B keywords(@Nullable final KeywordsMetaField keywords) {
        return super.keywords(keywords);
      }

      @Override
      public B topics(@Nullable final TopicsMetaField topics) {
        return super.topics(topics);
      }
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class TableData {
    @JsonProperty("table_cells")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<TableCell> tableCells;

    @JsonProperty("num_rows")
    private Integer numRows;

    @JsonProperty("num_cols")
    private Integer numCols;

    @JsonProperty("grid")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("grid")
    private List<List<TableCell>> grid;

    @JsonProperty("orientation")
    @Nullable
    private Orientation orientation;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class TableCell {
    @JsonProperty("bbox")
    private BoundingBox bbox;

    @JsonProperty("row_span")
    private Integer rowSpan;

    @JsonProperty("col_span")
    private Integer colSpan;

    @JsonProperty("start_row_offset_idx")
    private Integer startRowOffsetIdx;

    @JsonProperty("end_row_offset_idx")
    private Integer endRowOffsetIdx;

    @JsonProperty("start_col_offset_idx")
    private Integer startColOffsetIdx;

    @JsonProperty("end_col_offset_idx")
    private Integer endColOffsetIdx;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    @JsonProperty("column_header")
    private boolean columnHeader;

    @JsonProperty("row_header")
    private boolean rowHeader;

    @JsonProperty("row_section")
    private boolean rowSection;

    @JsonProperty("fillable")
    private boolean fillable;

    @JsonProperty("ref")
    @Nullable
    private RefItem ref;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class KeyValueItem implements FloatingItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private FloatingMeta meta;

    @JsonProperty("label")
    @JsonSetter(nulls = Nulls.SKIP)
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.KEY_VALUE_REGION;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("captions")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> captions;

    @JsonProperty("references")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> references;

    @JsonProperty("footnotes")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> footnotes;

    @JsonProperty("image")
    @Nullable
    private ImageRef image;

    @JsonProperty("graph")
    private GraphData graph;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "key_value_region");
    }

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class GraphData {
    @JsonProperty("cells")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<GraphCell> cells;

    @JsonProperty("links")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<GraphLink> links;

    public static class Builder {
    }
  }

  public enum GraphCellLabel {
    @JsonProperty("unspecified")
    UNSPECIFIED,
    @JsonProperty("key")
    KEY,
    @JsonProperty("value")
    VALUE,
    @JsonProperty("checkbox")
    CHECKBOX
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class GraphCell {
    @JsonProperty("label")
    private GraphCellLabel label;

    @JsonProperty("cell_id")
    private Integer cellId;

    @JsonProperty("text")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String text;

    @JsonProperty("orig")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String orig;

    @JsonProperty("prov")
    @Nullable
    private ProvenanceItem prov;

    @JsonProperty("item_ref")
    @Nullable
    private RefItem itemRef;

    public static class Builder {
    }
  }

  public enum GraphLinkLabel {
    @JsonProperty("unspecified")
    UNSPECIFIED,
    @JsonProperty("to_value")
    TO_VALUE,
    @JsonProperty("to_key")
    TO_KEY,
    @JsonProperty("to_parent")
    TO_PARENT,
    @JsonProperty("to_child")
    TO_CHILD
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class GraphLink {
    @JsonProperty("label")
    private GraphLinkLabel label;

    @JsonProperty("source_cell_id")
    private Integer sourceCellId;

    @JsonProperty("target_cell_id")
    private Integer targetCellId;

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class FormItem implements FloatingItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private FloatingMeta meta;

    @JsonProperty("label")
    @JsonSetter(nulls = Nulls.SKIP)
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.FORM;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("captions")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> captions;

    @JsonProperty("references")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> references;

    @JsonProperty("footnotes")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<RefItem> footnotes;

    @JsonProperty("image")
    @Nullable
    private ImageRef image;

    @JsonProperty("graph")
    private GraphData graph;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "form");
    }

    public static class Builder {
    }
  }

  /**
   * Represents a form field region container, grouping one or more related field items within a
   * document. Corresponds to the Python {@code FieldRegionItem} with label {@code "field_region"}.
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class FieldRegionItem implements DocItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private BaseMeta meta;

    @JsonProperty("label")
    @JsonSetter(nulls = Nulls.SKIP)
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.FIELD_REGION;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "field_region");
    }

    public static class Builder {
    }
  }

  /**
   * Represents a single form field item within a document, typically nested inside a
   * {@link FieldRegionItem}. Corresponds to the Python {@code FieldItem} with label
   * {@code "field_item"}.
   */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static final class FieldItem implements DocItem {
    @JsonProperty("self_ref")
    private String selfRef;

    @JsonProperty("parent")
    @Nullable
    private RefItem parent;

    @JsonProperty("children")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("child")
    private List<RefItem> children;

    @JsonProperty("content_layer")
    private ContentLayer contentLayer;

    @JsonProperty("meta")
    @Nullable
    private BaseMeta meta;

    @JsonProperty("label")
    @JsonSetter(nulls = Nulls.SKIP)
    @lombok.NonNull
    @lombok.Builder.Default
    private DocItemLabel label = DocItemLabel.FIELD_ITEM;

    @JsonProperty("prov")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("prov")
    private List<ProvenanceItem> prov;

    @JsonProperty("source")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular("source")
    private List<SourceType> source;

    @JsonProperty("comments")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    @lombok.Singular
    private List<FineRef> comments;

    @Override
    @Deprecated
    public String labelName() {
      return DoclingDocument.labelName(label, "field_item");
    }

    public static class Builder {
    }
  }

  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  @lombok.extern.jackson.Jacksonized
  @lombok.Builder(toBuilder = true)
  @lombok.Getter
  @lombok.ToString
  public static class PageItem {
    @JsonProperty("size")
    private Size size;

    @JsonProperty("image")
    @Nullable
    private ImageRef image;

    @JsonProperty("page_no")
    private Integer pageNo;

    public static class Builder {
    }
  }

  public static class Builder {
  }
}
