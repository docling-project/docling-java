package ai.docling.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import ai.docling.core.DoclingDocument.BaseMeta;
import ai.docling.core.DoclingDocument.BaseTextItem;
import ai.docling.core.DoclingDocument.CodeItem;
import ai.docling.core.DoclingDocument.ContentLayer;
import ai.docling.core.DoclingDocument.DescriptionMetaField;
import ai.docling.core.DoclingDocument.DocItem;
import ai.docling.core.DoclingDocument.DocItemLabel;
import ai.docling.core.DoclingDocument.FieldItem;
import ai.docling.core.DoclingDocument.FieldRegionItem;
import ai.docling.core.DoclingDocument.FloatingItem;
import ai.docling.core.DoclingDocument.FloatingMeta;
import ai.docling.core.DoclingDocument.FormItem;
import ai.docling.core.DoclingDocument.Formatting;
import ai.docling.core.DoclingDocument.FormulaItem;
import ai.docling.core.DoclingDocument.GroupItem;
import ai.docling.core.DoclingDocument.GroupLabel;
import ai.docling.core.DoclingDocument.KeyValueItem;
import ai.docling.core.DoclingDocument.KeywordsMetaField;
import ai.docling.core.DoclingDocument.ListItem;
import ai.docling.core.DoclingDocument.MoleculeMetaField;
import ai.docling.core.DoclingDocument.NodeItem;
import ai.docling.core.DoclingDocument.PictureClassificationMetaField;
import ai.docling.core.DoclingDocument.PictureClassificationPrediction;
import ai.docling.core.DoclingDocument.PictureItem;
import ai.docling.core.DoclingDocument.PictureMeta;
import ai.docling.core.DoclingDocument.RefItem;
import ai.docling.core.DoclingDocument.SectionHeaderItem;
import ai.docling.core.DoclingDocument.SummaryMetaField;
import ai.docling.core.DoclingDocument.TableCell;
import ai.docling.core.DoclingDocument.TableData;
import ai.docling.core.DoclingDocument.TableItem;
import ai.docling.core.DoclingDocument.TabularChartMetaField;
import ai.docling.core.DoclingDocument.TitleItem;
import ai.docling.core.DoclingDocument.TopicsMetaField;
import ai.docling.core.DoclingDocument.TrackItem;
import ai.docling.core.MarkdownTables.TableGrid;

/**
 * Port of the Markdown serializer of Python docling-core ({@code MarkdownDocSerializer}) with its
 * default parameters, as used by {@code DoclingDocument.export_to_markdown()}, and of its
 * plain-text variant ({@code PlainTextDocSerializer}), as used by
 * {@code DoclingDocument.export_to_text()}.
 * <p>
 * The structure follows the Python code: the document tree is walked once, each node is
 * serialized by its type, and the walk carries the set of already visited nodes, the list
 * nesting level, whether the node sits in an inline group and whether it sits in a table cell.
 * Only the default export options are supported (all body content, no page breaks, picture
 * placeholders and no text wrapping).
 * <p>
 * A single {@code markdown} flag switches between the two formats, where Python uses a separate
 * {@code PlainTextDocSerializer} subclass. Any Markdown-only decoration must check this flag, so
 * that it does not leak into {@link DoclingDocument#toText()}.
 */
final class MarkdownSerializer {

  /**
   * {@code DOCUMENT_TOKENS_EXPORT_LABELS} of Python docling-core: the labels exported by default.
   */
  private static final Set<DocItemLabel> EXPORT_LABELS = EnumSet.of(
      DocItemLabel.TITLE, DocItemLabel.DOCUMENT_INDEX, DocItemLabel.SECTION_HEADER, DocItemLabel.PARAGRAPH, DocItemLabel.TABLE, DocItemLabel.PICTURE, DocItemLabel.FORMULA, DocItemLabel.CHECKBOX_UNSELECTED, DocItemLabel.CHECKBOX_SELECTED, DocItemLabel.TEXT, DocItemLabel.LIST_ITEM, DocItemLabel.CODE, DocItemLabel.REFERENCE, DocItemLabel.PAGE_HEADER, DocItemLabel.PAGE_FOOTER, DocItemLabel.KEY_VALUE_REGION, DocItemLabel.EMPTY_VALUE, DocItemLabel.FIELD_REGION, DocItemLabel.FIELD_ITEM, DocItemLabel.FIELD_KEY, DocItemLabel.FIELD_VALUE, DocItemLabel.FIELD_HEADING, DocItemLabel.FIELD_HINT, DocItemLabel.MARKER, DocItemLabel.HANDWRITTEN_TEXT, DocItemLabel.TRACK, DocItemLabel.FOOTNOTE, DocItemLabel.CAPTION, DocItemLabel.FORM);

  private static final Set<String> SAFE_HYPERLINK_SCHEMES = Set.of("http", "https", "ftp", "ftps", "sftp", "mailto", "tel", "file");

  private static final String IMAGE_PLACEHOLDER = "<!-- image -->";

  private static final String BODY_REF = "#/body";

  private static final int INDENT = 4;

  private static final Pattern IMAGE_LINK = Pattern.compile("!\\[.*?\\]\\((.*?)\\)");

  private static final Pattern UNESCAPED_UNDERSCORE = Pattern.compile("(?<!\\\\)_");

  private static final Pattern BACKTICK_RUN = Pattern.compile("`+");

  private static final Pattern NUMBERED_MARKER = Pattern.compile("\\d+\\.", Pattern.UNICODE_CHARACTER_CLASS);

  private static final Pattern URI_SCHEME = Pattern.compile("([A-Za-z][A-Za-z0-9+.\\-]*):");

  private static final Pattern URI_IGNORED_CHARS = Pattern.compile("[\\t\\r\\n]");

  private static final Pattern MD_ENTITY = Pattern.compile("&(?=#?\\w+;)", Pattern.UNICODE_CHARACTER_CLASS);

  private static final Pattern MD_DESTINATION_UNSAFE = Pattern.compile("[\\x00-\\x20\\x7f()<>\"\\\\]");

  private static final Pattern SPECIAL_URL = Pattern.compile("(?i)((?:https?|wss?|ftp)://[^/?#]*)([?#].*)?");

  /**
   * A serialized part, with the document items it was made from, like {@code SerializationResult}.
   * {@code spans} is only read in {@link #serializeList}, to find the parent inline group of the
   * first span.
   */
  private record Result(
      String text,
      List<DocItem> spans) {
    static final Result EMPTY = new Result("", List.of());
  }

  private final DoclingDocument doc;

  /** {@code true} for the Markdown export, {@code false} for the plain-text export. */
  private final boolean markdown;

  private final Set<String> captionsOfSomeItem;

  private final Set<String> footnotesOfSomeItem;

  private final Set<String> satelliteDescendants;

  private final Set<String> excludedRefs;

  /**
   * The positions of the children of a list group, like their index in Python's
   * {@code group.children}, by the {@code self_ref} of the resolved child.
   */
  private record ChildPositions(
      Map<String, Integer> byChildRef) {

    /** The position of a child, or -1 if it is not a child of the group. */
    int of(NodeItem child) {
      return byChildRef.getOrDefault(selfRef(child), -1);
    }
  }

  /** The child positions of each list group, by the {@code self_ref} of the group. */
  private final Map<String, ChildPositions> listChildPositions = new HashMap<>();

  private MarkdownSerializer(DoclingDocument doc, boolean markdown) {
    this.doc = doc;
    this.markdown = markdown;
    this.captionsOfSomeItem = collectRefs(true);
    this.footnotesOfSomeItem = collectRefs(false);
    this.satelliteDescendants = satelliteDescendants();
    this.excludedRefs = excludedRefs();
  }

  /** Like {@code DoclingDocument.export_to_markdown()} with its default arguments. */
  static String toMarkdown(DoclingDocument doc) {
    return new MarkdownSerializer(doc, true).serialize(null, Params.DEFAULT, new HashSet<>()).text();
  }

  /** Like {@code DoclingDocument.export_to_text()} with its default arguments. */
  static String toText(DoclingDocument doc) {
    return new MarkdownSerializer(doc, false).serialize(null, Params.DEFAULT, new HashSet<>()).text();
  }

  /**
   * Like {@code DocSerializer.serialize(item=...)}: serializes one node and its subtree as Markdown.
   * Throws for a node type the serializer does not handle.
   * <p>
   * Only {@code NodeItemTests} calls this, to check that every node type is exported. It is not part
   * of the API.
   */
  static String serializeNode(DoclingDocument doc, NodeItem node) {
    return new MarkdownSerializer(doc, true).serialize(node, Params.DEFAULT, new HashSet<>()).text();
  }

  // ---------------------------------------------------------------------------------------------
  // document walk
  // ---------------------------------------------------------------------------------------------

  /**
   * The keyword arguments Python passes down its recursive serializer calls.
   */
  private record Params(
      int listLevel,
      boolean inlineScope,
      boolean inTableCell,
      boolean nestedInTable) {
    static final Params DEFAULT = new Params(0, false, false, false);

    Params withListLevel(int listLevel) {
      return new Params(listLevel, inlineScope, inTableCell, nestedInTable);
    }

    Params withInlineScope(boolean inlineScope) {
      return new Params(listLevel, inlineScope, inTableCell, nestedInTable);
    }

    Params withInTableCell(boolean inTableCell) {
      return new Params(listLevel, inlineScope, inTableCell, nestedInTable);
    }

    Params withNestedInTable(boolean nestedInTable) {
      return new Params(listLevel, inlineScope, inTableCell, nestedInTable);
    }
  }

  /**
   * Serializes a node, like {@code DocSerializer.serialize}. {@code params} carries the list
   * nesting level, the inline scope and the {@code in_table_cell} and {@code _nested_in_table}
   * keyword arguments that Python passes down.
   */
  private Result serialize(@Nullable NodeItem item, Params params, Set<String> visited) {
    NodeItem myItem = (item != null) ? item : doc.getBody();
    List<Result> parts = new ArrayList<>();

    if ((item == null) || BODY_REF.equals(myItem.getSelfRef())) {
      Result bodyMeta = null;

      if (hasMeta(myItem)) {
        Result candidate = serializeMeta(myItem);

        if (!candidate.text().isEmpty()) {
          bodyMeta = candidate;
        }
      }

      if (visited.add(selfRef(myItem))) {
        Result part = join(getParts(null, Params.DEFAULT, new HashSet<>()), "\n\n", true);

        if (!part.text().isEmpty()) {
          parts.add(part);
        }

        if (bodyMeta != null) {
          parts.add(bodyMeta);
        }

        return join(parts, "\n\n", true);
      }

      return Result.EMPTY;
    }

    visited.add(selfRef(myItem));

    Result metaPart = null;

    if (hasMeta(myItem)) {
      Result candidate = serializeMeta(myItem);

      if (!candidate.text().isEmpty()) {
        metaPart = candidate;
      }
    }

    Result part;

    if ((myItem instanceof GroupItem group) && (group.getLabel() == GroupLabel.LIST)) {
      part = serializeList(group, params, visited);
    }
    else if ((myItem instanceof GroupItem group) && (group.getLabel() == GroupLabel.INLINE)) {
      List<Result> inlineParts = getParts(group, params.withInlineScope(true), visited);
      part = join(inlineParts, "", true);
    }
    else if (myItem instanceof BaseTextItem textItem) {
      String ref = selfRef(textItem);

      if (captionsOfSomeItem.contains(ref) || footnotesOfSomeItem.contains(ref)) {
        // those are serialized by the floating item holding them
        return Result.EMPTY;
      }

      part = excludedRefs.contains(ref) ? Result.EMPTY : serializeText(textItem, params, visited);
    }
    else if (myItem instanceof TableItem table) {
      part = serializeTable(table, params, visited);
    }
    else if (myItem instanceof PictureItem picture) {
      part = serializePicture(picture, params, visited);
    }
    else if (myItem instanceof KeyValueItem) {
      part = excludedRefs.contains(selfRef(myItem)) ? Result.EMPTY : of("<!-- missing-key-value-item -->", myItem);
    }
    else if (myItem instanceof FormItem) {
      part = excludedRefs.contains(selfRef(myItem)) ? Result.EMPTY : of("<!-- missing-form-item -->", myItem);
    }
    else {
      part = serializeFallback(myItem, params, visited);
    }

    parts.add(part);

    if (metaPart != null) {
      parts.add(metaPart);
    }

    return join(parts, "\n\n", true);
  }

  /**
   * Serializes the nodes no other serializer handles, like {@code MarkdownFallbackSerializer.serialize}
   * in Python: generic groups, and the field regions and field items, which have no text of their own.
   * <p>
   * Python writes {@code <!-- missing-text -->} for any other document item. This method throws
   * instead: the node types are sealed, so a node type reaching this point is a bug that a test must
   * catch, not content to drop silently.
   */
  private Result serializeFallback(NodeItem item, Params params, Set<String> visited) {
    if (item instanceof GroupItem group) {
      return join(getParts(group, params.withListLevel(0).withInlineScope(false), visited), "\n\n", true);
    }

    if (item instanceof TrackItem track) {
      List<Result> parts = new ArrayList<>();
      parts.add(serializeCaptions(track, params, visited, false));

      if (markdown && (track.getImage() != null) && !excludedRefs.contains(selfRef(track))) {
        parts.add(of(IMAGE_PLACEHOLDER, track));
      }

      parts.addAll(getParts(track, params.withListLevel(0).withInlineScope(false), visited));
      return join(parts, "\n\n", true);
    }

    if ((item instanceof FieldRegionItem) || (item instanceof FieldItem)) {
      return Result.EMPTY;
    }

    throw new IllegalStateException("Unsupported node type in export: " + item.getClass().getName());
  }

  /** The serialized descendants of a node, like {@code DocSerializer.get_parts}. */
  private List<Result> getParts(@Nullable NodeItem item, Params params, Set<String> visited) {
    List<Result> parts = new ArrayList<>();
    walk(item, true, false, node -> {
      String ref = selfRef(node);

      if (visited.contains(ref) || skipInWalk(node, item)) {
        return;
      }

      visited.add(ref);
      Result part = serialize(node, params, visited);

      if (!part.text().isEmpty()) {
        parts.add(part);
      }
    });
    return parts;
  }

  /**
   * Depth-first walk over a subtree, like {@code DoclingDocument.iterate_items(with_groups=True)}:
   * nodes outside the body layer are skipped (when {@code bodyOnly}) but their children are still
   * visited, and the children of a picture are only visited when {@code traversePictures}, its
   * captions excepted.
   */
  private void walk(@Nullable NodeItem root, boolean bodyOnly, boolean traversePictures, Consumer<NodeItem> visitor) {
    walk(root, bodyOnly, traversePictures, visitor, new HashSet<>());
  }

  /**
   * {@code path} holds the refs of the nodes from the root of this walk down to {@code root}, so a
   * child that references one of its ancestors is reported instead of recursing forever.
   */
  private void walk(@Nullable NodeItem root, boolean bodyOnly, boolean traversePictures, Consumer<NodeItem> visitor, Set<String> path) {
    NodeItem node = (root != null) ? root : doc.getBody();
    String nodeRef = selfRef(node);

    if (!path.add(nodeRef)) {
      throw new IllegalArgumentException("Cyclic child reference in document: " + nodeRef);
    }

    if (!bodyOnly || (layer(node) == ContentLayer.BODY)) {
      visitor.accept(node);
    }

    Set<String> allowedPictureRefs = (node instanceof PictureItem picture) ?
        nonNull(picture.getCaptions()).stream().map(RefItem::getRef).collect(Collectors.toSet()) :
        null;

    for (RefItem childRef : children(node)) {
      NodeItem child = resolve(childRef);

      if ((child != null) && ((allowedPictureRefs == null) || traversePictures || allowedPictureRefs.contains(selfRef(child)))) {
        walk(child, bodyOnly, traversePictures, visitor, path);
      }
    }

    path.remove(nodeRef);
  }

  /** Skips the content of captions, which their floating item serializes, like {@code _skip_in_walk}. */
  private boolean skipInWalk(NodeItem node, @Nullable NodeItem root) {
    if (!satelliteDescendants.contains(selfRef(node))) {
      return false;
    }

    if (root == null) {
      return true;
    }

    String rootRef = selfRef(root);
    return !satelliteDescendants.contains(rootRef) && !captionsOfSomeItem.contains(rootRef);
  }

  private Set<String> collectRefs(boolean captions) {
    Set<String> refs = new HashSet<>();
    walk(null, false, true, node -> (captions ?
        captions(node) :
        footnotes(node)).stream()
        .map(RefItem::getRef)
        .forEach(refs::add));

    return refs;
  }

  private Set<String> satelliteDescendants() {
    Set<String> refs = new HashSet<>();

    for (String ref : captionsOfSomeItem) {
      NodeItem caption = resolve(ref);

      if (caption != null) {
        walk(caption, false, true, node -> {
          if (!selfRef(node).equals(ref)) {
            refs.add(selfRef(node));
          }
        });
      }
    }

    return refs;
  }

  /** Items left out of the export, like {@code DocSerializer.get_excluded_refs} with default parameters. */
  private Set<String> excludedRefs() {
    Set<String> refs = new HashSet<>();
    walk(null, true, true, node -> {
      if ((node instanceof DocItem docItem) && (!EXPORT_LABELS.contains(docItem.getLabel()) || (layer(node) != ContentLayer.BODY))) {
        refs.add(selfRef(node));
      }
    });

    // rich cells own subtrees, which are excluded with their table
    for (TableItem table : nonNull(doc.getTables())) {
      if (refs.contains(selfRef(table)) || (layer(table) != ContentLayer.BODY)) {
        refs.add(selfRef(table));

        var cells = Optional.ofNullable(table.getData())
            .map(TableData::getTableCells)
            .orElseGet(List::of);

        cells.stream()
            .map(TableCell::getRef)
            .filter(Objects::nonNull)
            .map(this::resolve)
            .filter(Objects::nonNull)
            .forEach(root -> walk(root, false, true, node -> refs.add(selfRef(node))));
      }
    }

    return refs;
  }

  // ---------------------------------------------------------------------------------------------
  // groups
  // ---------------------------------------------------------------------------------------------

  private Result serializeList(GroupItem item, Params params, Set<String> visited) {
    List<Result> parts = getParts(item, params.withListLevel(params.listLevel() + 1), visited);
    List<Result> myParts = new ArrayList<>();

    for (Result p : parts) {
      NodeItem group = null;

      if (!myParts.isEmpty() && !p.text().isEmpty() && !p.spans().isEmpty()) {
        RefItem parent = p.spans().get(0).getParent();
        NodeItem resolved = (parent != null) ? resolve(parent) : null;

        if (isGroup(resolved, GroupLabel.INLINE)) {
          group = resolved;
        }
      }

      if (group != null) {
        // append to the last part; a group that is the child of a text item keeps the host separator
        RefItem hostRef = group.getParent();
        NodeItem host = (hostRef != null) ? resolve(hostRef) : null;
        String sepHost = ((host instanceof BaseTextItem hostText) && !text(hostText).isEmpty()) ? " " : "";
        Result last = myParts.remove(myParts.size() - 1);
        List<DocItem> spans = new ArrayList<>(last.spans());
        spans.addAll(p.spans());
        myParts.add(new Result(last.text() + sepHost + p.text(), spans));
      }
      else {
        myParts.add(p);
      }
    }

    String indent = " ".repeat(params.listLevel() * INDENT);
    StringBuilder text = new StringBuilder();

    for (int i = 0; i < myParts.size(); i++) {
      String partText = myParts.get(i).text();

      if (i > 0) {
        text.append('\n');
      }

      // sublists are already indented
      text.append((!partText.isEmpty() && (partText.charAt(0) == ' ')) ? partText : indent + partText);
    }

    return of(text.toString(), myParts);
  }

  // ---------------------------------------------------------------------------------------------
  // text items
  // ---------------------------------------------------------------------------------------------

  private Result serializeText(BaseTextItem item, Params params, Set<String> visited) {
    List<Result> resParts = new ArrayList<>();
    boolean escape = true;

    String text;
    boolean processingPending;
    NodeItem inlineChild = ((item.getChildren() != null) && (item.getChildren().size() == 1)) ? resolve(item.getChildren().get(0)) : null;
    boolean hasInlineRepr = text(item).isEmpty() && isGroup(inlineChild, GroupLabel.INLINE);

    if (hasInlineRepr) {
      // Python passes nothing but the visited set here
      text = serialize(inlineChild, Params.DEFAULT, visited).text();
      processingPending = false;
    }
    else {
      text = text(item);
      processingPending = true;
    }

    DocItemLabel label = item.getLabel();

    if ((label == DocItemLabel.CHECKBOX_SELECTED) || (label == DocItemLabel.CHECKBOX_UNSELECTED)) {
      String box = (label == DocItemLabel.CHECKBOX_SELECTED) ? "[x]" : "[ ]";
      // the syntax needs a space after the box, unless the text brings its own
      text = PyStrings.startsWithSpace(text) ? "- " + box + text : "- " + box + " " + text;
    }

    String textPart;

    if ((item instanceof ListItem) || (item instanceof TitleItem) || (item instanceof SectionHeaderItem)) {
      if (!hasInlineRepr) {
        if (item instanceof ListItem) {
          text = mdLineBreaks(text);
        }
        else {
          text = headingLineBreaks(text);
        }

        text = postProcess(text, true, true, item.getFormatting(), item.getHyperlink());
        processingPending = false;
      }

      if (item instanceof ListItem listItem) {
        textPart = listItemText(listItem, text);
      }
      else {
        textPart = formatHeading(text, item, params.inTableCell());
      }
    }
    else if (item instanceof CodeItem code) {
      if (markdown) {
        // inline items and all hyperlinks: format as code span
        boolean span = params.inlineScope() || (item.getHyperlink() != null);
        textPart = span ? codeSpan(text) : codeBlock(text, code.getCodeLanguage());
      }
      else {
        textPart = text;
      }

      escape = false;
    }
    else if (item instanceof FormulaItem formula) {
      if (!text.isEmpty()) {
        textPart = params.inlineScope() ? "$" + text + "$" : "$$" + text + "$$";
      }
      else if ((formula.getOrig() != null) && !formula.getOrig().isEmpty()) {
        textPart = "<!-- formula-not-decoded -->";
      }
      else {
        textPart = "";
      }

      escape = false;
    }
    else {
      textPart = mdLineBreaks(text);
    }

    if (!textPart.isEmpty()) {
      resParts.add(of(textPart, item));
    }

    if (item instanceof CodeItem code) {
      // Python passes the keyword arguments without the visited set and the table cell flag
      Result footnotes = serializeFootnotes(code);

      if (!footnotes.text().isEmpty()) {
        resParts.add(footnotes);
      }

      Result captions = serializeCaptions(code, Params.DEFAULT.withNestedInTable(params.nestedInTable()), new HashSet<>(), true);

      if (!captions.text().isEmpty()) {
        resParts.add(captions);
      }
    }

    String result = join(resParts, params.inlineScope() ? " " : "\n\n", false).text();

    if (processingPending) {
      result = postProcess(result, escape, escape, item.getFormatting(), item.getHyperlink());
    }

    return of(result, resParts);
  }

  private String listItemText(ListItem item, String text) {
    String marker = (item.getMarker() != null) ? item.getMarker() : "-";
    List<String> pieces = new ArrayList<>();
    // any Unicode letter or digit makes the original marker informative; bullet glyphs do not
    boolean caseAuto = marker.codePoints().anyMatch(PyStrings::isAlnum);
    boolean caseAlreadyValid = marker.equals("-") || marker.equals("*") || marker.equals("+") || NUMBERED_MARKER.matcher(marker).matches();

    if (!caseAlreadyValid) {
      String mdMarker = "-";
      NodeItem listGroup = (item.getParent() != null) ? resolve(item.getParent()) : null;

      if (isGroup(listGroup, GroupLabel.LIST) && firstItemIsEnumerated((GroupItem) listGroup) && marker.isEmpty()) {
        // the position is a map lookup instead of a scan that resolves every sibling; keying it by
        // the self_ref of the resolved child matches Python's child.resolve(doc) == item, since the
        // self_refs of a document are unique
        int pos = childPositions((GroupItem) listGroup).of(item);
        mdMarker = (pos + 1) + ".";
      }

      pieces.add(mdMarker);
    }

    if (!marker.isEmpty() && (caseAuto || caseAlreadyValid)) {
      pieces.add(marker);
    }

    pieces.add(text);
    return String.join(" ", pieces);
  }

  private ChildPositions childPositions(GroupItem group) {
    return listChildPositions.computeIfAbsent(selfRef(group), ref -> {
      Map<String, Integer> positions = new HashMap<>();
      List<RefItem> children = children(group);

      for (int i = 0; i < children.size(); i++) {
        NodeItem child = resolve(children.get(i));

        if (child != null) {
          positions.putIfAbsent(selfRef(child), i);
        }
      }

      return new ChildPositions(positions);
    });
  }

  private boolean firstItemIsEnumerated(GroupItem group) {
    List<RefItem> children = group.getChildren();
    return (children != null) && !children.isEmpty() && (resolve(children.get(0)) instanceof ListItem first) && first.isEnumerated();
  }

  private String formatHeading(String text, BaseTextItem item, boolean inTableCell) {
    if (!markdown || inTableCell) {
      return text;
    }

    int numHashes = 1;

    if (item instanceof SectionHeaderItem header) {
      numHashes = Math.min(((header.getLevel() != null) ? header.getLevel() : 1) + 1, 6);
    }

    return "#".repeat(numHashes) + " " + text;
  }

  /** Single newlines become GFM hard line breaks; paragraph breaks stay. */
  private String mdLineBreaks(String text) {
    if (!markdown) {
      return text;
    }

    return Arrays.stream(text.split("\n\n", -1))
        .map(paragraph -> paragraph.replace("\n", "  \n"))
        .collect(Collectors.joining("\n\n"));
  }

  /** Headings cannot span lines in Markdown. */
  private String headingLineBreaks(String text) {
    return markdown ? text.replace("\n", " ") : text;
  }

  private static int longestBacktickRun(String text) {
    return BACKTICK_RUN.matcher(text).results()
        .mapToInt(run -> run.end() - run.start())
        .max()
        .orElse(0);
  }

  private static String codeSpan(String text) {
    String ticks = "`".repeat(longestBacktickRun(text) + 1);
    String normalized = text.replace("\r\n", "\n").replace("\r", "\n").replace("\n", " ");
    boolean needsSpacePadding = normalized.startsWith(" ") && normalized.endsWith(" ") && !normalized.replace(" ", "").isEmpty();
    String pad = (text.startsWith("`") || text.endsWith("`") || needsSpacePadding) ? " " : "";
    return ticks + pad + text + pad + ticks;
  }

  private static String codeBlock(String text, @Nullable String codeLanguage) {
    var fence = "`".repeat(Math.max(3, longestBacktickRun(text) + 1));
    // Unlike Python's enum, the Java model accepts arbitrary strings that could break the fence.
    var language = Optional.ofNullable(codeLanguage)
        .filter(value -> !value.equalsIgnoreCase("unknown"))
        .filter(value -> !value.contains("`") && !value.contains("\n") && !value.contains("\r"))
        .map(value -> value.toLowerCase(Locale.ROOT))
        .orElse("");
    return "%s%s\n%s\n%s".formatted(fence, language, text, fence);
  }

  // ---------------------------------------------------------------------------------------------
  // floating items
  // ---------------------------------------------------------------------------------------------

  private Result serializeTable(TableItem item, Params params, Set<String> visited) {
    if (params.nestedInTable()) {
      // a table inside a table cell is flattened into the text of its cells
      markSubtreeVisited(item, visited);
      return of(collectSubtreeText(item), item);
    }

    List<Result> resParts = new ArrayList<>();
    Result captions = serializeCaptions(item, params.withNestedInTable(false), visited, false);

    if (!captions.text().isEmpty()) {
      resParts.add(captions);
    }

    if (!excludedRefs.contains(selfRef(item))) {
      TableGrid grid = TableGrid.of(item.getData());
      List<List<String>> rows = new ArrayList<>();
      Map<String, String> richTexts = new HashMap<>();

      for (List<TableCell> row : grid.rows()) {
        List<String> renderedRow = new ArrayList<>();

        for (TableCell cell : row) {
          String cellText;

          if (cell.getRef() != null) {
            String key = MarkdownTables.intValue(cell.getStartRowOffsetIdx()) + "," + MarkdownTables.intValue(cell.getStartColOffsetIdx());
            cellText = richTexts.get(key);

            if (cellText == null) {
              NodeItem refItem = resolve(cell.getRef());
              cellText = (refItem != null) ? serialize(refItem, Params.DEFAULT.withInTableCell(true).withNestedInTable(true), visited).text() : "";
              richTexts.put(key, cellText);
            }
          }
          else {
            cellText = MarkdownTables.text(cell);
          }

          // newlines and pipes must be escaped in every cell so the table stays valid
          renderedRow.add(cellText.replace("\n", " ").replace("|", "&#124;"));
        }

        rows.add(renderedRow);
      }

      String tableText = rows.isEmpty() ? "" : MarkdownTables.render(rows, grid.countHeaderRows());

      if (!tableText.isEmpty()) {
        resParts.add(of(tableText, item));
      }
    }

    Result footnotes = serializeFootnotes(item);

    if (!footnotes.text().isEmpty()) {
      resParts.add(footnotes);
    }

    return join(resParts, "\n\n", false);
  }

  private Result serializePicture(PictureItem item, Params params, Set<String> visited) {
    List<Result> resParts = new ArrayList<>();
    Result captions = serializeCaptions(item, params, visited, false);

    if (!captions.text().isEmpty()) {
      resParts.add(captions);
    }

    if (!excludedRefs.contains(selfRef(item))) {
      String placeholder = markdown ? IMAGE_PLACEHOLDER : "";

      if (!placeholder.isEmpty()) {
        resParts.add(of(placeholder, item));
      }
    }

    Result footnotes = serializeFootnotes(item);

    if (!footnotes.text().isEmpty()) {
      resParts.add(footnotes);
    }

    return join(resParts, "\n\n", true);
  }

  /**
   * The captions of a floating item, like {@code DocSerializer.serialize_captions}; each caption
   * is followed by its own children, serialized inline.
   */
  private Result serializeCaptions(FloatingItem item, Params params, Set<String> visited, boolean freshVisitedPerCaption) {
    List<Result> results = new ArrayList<>();

    for (RefItem ref : nonNull(item.getCaptions())) {
      NodeItem caption = resolve(ref);

      if ((caption instanceof BaseTextItem captionItem) && (layer(caption) == ContentLayer.BODY) && !excludedRefs.contains(selfRef(caption))) {
        List<Result> parts = new ArrayList<>();
        parts.add(of(postProcess(text(captionItem), true, true, null, null), caption));
        parts.addAll(getParts(caption, params.withListLevel(0).withInlineScope(true), freshVisitedPerCaption ? new HashSet<>() : visited));
        results.add(join(parts, " ", true));
      }
    }

    return join(results, " ", false);
  }

  /** The footnotes of a floating item, one paragraph each. */
  private Result serializeFootnotes(FloatingItem item) {
    List<Result> results = nonNull(item.getFootnotes()).stream()
        .map(this::resolve)
        .filter(BaseTextItem.class::isInstance)
        .map(BaseTextItem.class::cast)
        .filter(footnote -> !excludedRefs.contains(selfRef(footnote)))
        .map(footnote -> of(text(footnote), footnote))
        .toList();
    String text = join(results, "\n\n", false).text();
    return new Result(postProcess(text, true, true, null, null), join(results, "", false).spans());
  }

  private void markSubtreeVisited(NodeItem item, Set<String> visited) {
    visited.add(selfRef(item));

    for (RefItem childRef : children(item)) {
      NodeItem child = resolve(childRef);

      if (child != null) {
        markSubtreeVisited(child, visited);
      }
    }
  }

  /** All text of a subtree, with nested tables flattened, like {@code _collect_subtree_text}. */
  private String collectSubtreeText(NodeItem item) {
    List<String> parts = new ArrayList<>();

    if (item instanceof TableItem table) {
      if (excludedRefs.contains(selfRef(table))) {
        return "";
      }

      Set<String> seenRichOrigins = new HashSet<>();

      for (List<TableCell> row : TableGrid.of(table.getData()).rows()) {
        for (TableCell cell : row) {
          String cellText;

          if (cell.getRef() != null) {
            String origin = MarkdownTables.intValue(cell.getStartRowOffsetIdx()) + "," + MarkdownTables.intValue(cell.getStartColOffsetIdx());
            // a rich cell spanning several slots is read once, at its first slot
            NodeItem refItem = seenRichOrigins.add(origin) ? resolve(cell.getRef()) : null;
            cellText = (refItem != null) ? collectSubtreeText(refItem) : "";
          }
          else {
            cellText = MarkdownTables.text(cell);
          }

          if (!cellText.isEmpty()) {
            parts.add(cellText);
          }
        }
      }

      return String.join(" ", parts);
    }

    if ((item instanceof BaseTextItem textItem) && !excludedRefs.contains(selfRef(item)) && !text(textItem).isEmpty()) {
      parts.add(text(textItem));
    }

    parts.addAll(children(item).stream()
        .map(this::resolve)
        .filter(Objects::nonNull)
        .map(this::collectSubtreeText)
        .filter(Predicate.not(String::isEmpty))
        .toList());
    // inline runs carry their own boundary whitespace
    return String.join(isGroup(item, GroupLabel.INLINE) ? "" : " ", parts);
  }

  // ---------------------------------------------------------------------------------------------
  // meta
  // ---------------------------------------------------------------------------------------------

  private boolean hasMeta(NodeItem item) {
    return (item.getMeta() != null) || !annotations(item).isEmpty();
  }

  /**
   * The meta of an item, one paragraph per field, like {@code MarkdownMetaSerializer}. Legacy
   * picture and table annotations count as the meta fields Python migrates them to on load.
   * Custom fields and the language, entities and code fields are not rendered.
   */
  private Result serializeMeta(NodeItem item) {
    boolean isDocItem = item instanceof DocItem;

    if (excludedRefs.contains(selfRef(item))) {
      return isDocItem ? of("", item) : Result.EMPTY;
    }

    BaseMeta meta = item.getMeta();
    List<Map<String, Object>> annotations = annotations(item);
    List<String> texts = new ArrayList<>();

    if (meta != null) {
      addMetaText(texts, summary(meta.getSummary()));
      addMetaText(texts, values(meta.getKeywords()));
      addMetaText(texts, values(meta.getTopics()));

      if (meta instanceof FloatingMeta floating) {
        addMetaText(texts, description(floating.getDescription(), annotations));
      }

      if (meta instanceof PictureMeta picture) {
        addMetaText(texts, classification(picture.getClassification(), annotations));
        addMetaText(texts, molecule(picture.getMolecule(), annotations));
        addMetaText(texts, tabularChart(picture.getTabularChart(), annotations));
      }
    }
    else if (item instanceof PictureItem) {
      addMetaText(texts, description(null, annotations));
      addMetaText(texts, classification(null, annotations));
      addMetaText(texts, molecule(null, annotations));
      addMetaText(texts, tabularChart(null, annotations));
    }
    else if (item instanceof TableItem) {
      addMetaText(texts, description(null, annotations));
    }

    String text = String.join("\n\n", texts);
    return isDocItem ? of(text, item) : new Result(text, List.of());
  }

  private static void addMetaText(List<String> texts, @Nullable String text) {
    if ((text != null) && !text.isEmpty()) {
      texts.add(text);
    }
  }

  private static @Nullable String summary(@Nullable SummaryMetaField field) {
    return (field != null) ? field.getText() : null;
  }

  private static @Nullable String values(@Nullable Object field) {
    if (field instanceof KeywordsMetaField keywords) {
      return String.join(", ", keywords.getValues());
    }

    if (field instanceof TopicsMetaField topics) {
      return String.join(", ", topics.getValues());
    }

    return null;
  }

  private static @Nullable String description(@Nullable DescriptionMetaField field, List<Map<String, Object>> annotations) {
    if (field != null) {
      return field.getText();
    }

    Map<String, Object> annotation = firstAnnotation(annotations, "description");
    return ((annotation != null) && (annotation.get("text") instanceof String text)) ? text : null;
  }

  private static @Nullable String classification(@Nullable PictureClassificationMetaField field, List<Map<String, Object>> annotations) {
    String className = null;

    if (field != null) {
      PictureClassificationPrediction main = mainPrediction(nonNull(field.getPredictions()), PictureClassificationPrediction::getConfidence);
      className = (main != null) ? main.getClassName() : null;
    }
    else {
      Map<String, Object> annotation = firstAnnotation(annotations, "classification");

      if ((annotation != null) && (annotation.get("predicted_classes") instanceof List<?> predictions)) {
        Object main = mainPrediction(predictions, MarkdownSerializer::legacyConfidence);

        if ((main instanceof Map<?, ?> map) && (map.get("class_name") instanceof String name)) {
          className = name;
        }
      }
    }

    if (className == null) {
      return null;
    }

    return PyStrings.capitalize(className.replace("__", "_").replace("_", " "));
  }

  /**
   * The prediction with the highest confidence, like {@code PictureClassificationMetaField.get_main_prediction}:
   * the first of equal ones, and the first prediction when none has a confidence.
   */
  private static <T> @Nullable T mainPrediction(List<T> predictions, Function<T, @Nullable Double> confidence) {
    return predictions.stream()
        .filter(prediction -> confidence.apply(prediction) != null)
        .reduce((main, prediction) -> (confidence.apply(prediction) > confidence.apply(main)) ? prediction : main)
        .orElseGet(() -> predictions.stream().filter(Objects::nonNull).findFirst().orElse(null));
  }

  private static @Nullable Double legacyConfidence(@Nullable Object prediction) {
    return ((prediction instanceof Map<?, ?> map) && (map.get("confidence") instanceof Number number)) ? number.doubleValue() : null;
  }

  private static @Nullable String molecule(@Nullable MoleculeMetaField field, List<Map<String, Object>> annotations) {
    if (field != null) {
      return field.getSmi();
    }

    Map<String, Object> annotation = firstAnnotation(annotations, "molecule_data");
    return ((annotation != null) && (annotation.get("smi") instanceof String smi)) ? smi : null;
  }

  private static @Nullable String tabularChart(@Nullable TabularChartMetaField field, List<Map<String, Object>> annotations) {
    TableData data = null;

    if (field != null) {
      data = field.getChartData();
    }
    else {
      Map<String, Object> annotation = firstAnnotation(annotations, "tabular_chart_data");

      if ((annotation != null) && (annotation.get("chart_data") instanceof Map<?, ?> chartData)) {
        data = MarkdownTables.tableDataFromMap(chartData);
      }
    }

    if (data == null) {
      return null;
    }

    // like exporting the chart data as a table of its own document
    TableGrid grid = TableGrid.of(data);
    List<List<String>> rows = grid.rows().stream()
        .map(row -> row.stream().map(cell -> MarkdownTables.text(cell).replace("\n", " ").replace("|", "&#124;")).toList())
        .toList();
    String text = rows.isEmpty() ? "" : PyStrings.strip(MarkdownTables.render(rows, grid.countHeaderRows()));
    return text.isEmpty() ? null : text;
  }

  private static @Nullable Map<String, Object> firstAnnotation(List<Map<String, Object>> annotations, String kind) {
    return annotations.stream()
        .filter(annotation -> (annotation != null) && kind.equals(annotation.get("kind")))
        .findFirst()
        .orElse(null);
  }

  // ---------------------------------------------------------------------------------------------
  // text post-processing
  // ---------------------------------------------------------------------------------------------

  /** Escaping, formatting and hyperlinks, like {@code MarkdownDocSerializer.post_process}. */
  private String postProcess(String text, boolean escapeHtml, boolean escapeUnderscores, @Nullable Formatting formatting, @Nullable String hyperlink) {
    String res = text;

    if (escapeUnderscores && markdown) {
      res = escapeUnderscores(text);
    }

    if (escapeHtml && markdown) {
      res = PyStrings.escapeHtml(res);
    }

    // move the whitespace at the edges of a run outside the decoration markers
    String core = PyStrings.strip(res);

    if (core.isEmpty()) {
      return res;
    }

    String lead = res.substring(0, res.length() - PyStrings.lstrip(res).length());
    String trail = res.substring(PyStrings.rstrip(res).length());
    String decorated = core;

    if ((formatting != null) && markdown) {
      if (formatting.isBold()) {
        decorated = "**" + decorated + "**";
      }

      if (formatting.isItalic()) {
        decorated = "*" + decorated + "*";
      }

      if (formatting.isStrikethrough()) {
        decorated = "~~" + decorated + "~~";
      }
    }

    if ((hyperlink != null) && markdown) {
      String uri = hyperlinkUri(hyperlink);

      if (isSafeHyperlink(uri)) {
        decorated = "[" + decorated + "](" + markdownLinkDestination(uri) + ")";
      }
    }

    return lead + decorated + trail;
  }

  /** Escapes underscores, except in image links. */
  private static String escapeUnderscores(String text) {
    StringBuilder sb = new StringBuilder();
    int lastEnd = 0;
    Matcher m = IMAGE_LINK.matcher(text);

    while (m.find()) {
      sb.append(UNESCAPED_UNDERSCORE.matcher(text.substring(lastEnd, m.start())).replaceAll("\\\\_"));
      sb.append(m.group());
      lastEnd = m.end();
    }

    if (lastEnd < text.length()) {
      sb.append(UNESCAPED_UNDERSCORE.matcher(text.substring(lastEnd)).replaceAll("\\\\_"));
    }

    return sb.toString();
  }

  /**
   * The hyperlink as Python prints it: a URL as it is (with the path {@code /} pydantic adds to a
   * bare web address), anything else as a normalized POSIX path.
   */
  static String hyperlinkUri(String hyperlink) {
    if (URI_SCHEME.matcher(hyperlink).lookingAt()) {
      Matcher m = SPECIAL_URL.matcher(hyperlink);

      if (m.matches()) {
        return m.group(1) + "/" + ((m.group(2) != null) ? m.group(2) : "");
      }

      return hyperlink;
    }

    String root;

    if (hyperlink.startsWith("//") && !hyperlink.startsWith("///")) {
      root = "//";
    }
    else if (hyperlink.startsWith("/")) {
      root = "/";
    }
    else {
      root = "";
    }

    String path = root + Arrays.stream(hyperlink.split("/"))
        .filter(segment -> !segment.isEmpty() && !segment.equals("."))
        .collect(Collectors.joining("/"));
    return path.isEmpty() ? "." : path;
  }

  /** Whether a hyperlink is relative or uses an allowlisted scheme, like {@code is_safe_hyperlink}. */
  static boolean isSafeHyperlink(String uri) {
    String cleaned = URI_IGNORED_CHARS.matcher(uri).replaceAll("");
    int start = 0;

    while ((start < cleaned.length()) && (cleaned.charAt(start) <= 0x20)) {
      start++;
    }

    Matcher m = URI_SCHEME.matcher(cleaned.substring(start));

    if (!m.lookingAt()) {
      return true;
    }

    String scheme = m.group(1).toLowerCase(Locale.ROOT);
    return (scheme.length() == 1) || SAFE_HYPERLINK_SCHEMES.contains(scheme);
  }

  /** A link destination that cannot end a Markdown inline link early. */
  static String markdownLinkDestination(String uri) {
    String res = MD_ENTITY.matcher(uri).replaceAll("&amp;");
    Matcher m = MD_DESTINATION_UNSAFE.matcher(res);
    StringBuilder sb = new StringBuilder();

    while (m.find()) {
      m.appendReplacement(sb, String.format("%%%02X", (int) m.group().charAt(0)));
    }

    m.appendTail(sb);
    return sb.toString();
  }

  // ---------------------------------------------------------------------------------------------
  // results and model access
  // ---------------------------------------------------------------------------------------------

  private static Result of(String text, NodeItem item) {
    return new Result(text, (item instanceof DocItem docItem) ? List.of(docItem) : List.of());
  }

  /** A result made of parts, with their spans merged, like {@code create_ser_result}. */
  private Result of(String text, List<Result> parts) {
    Set<String> ids = new HashSet<>();
    List<DocItem> spans = new ArrayList<>();

    for (Result part : parts) {
      for (DocItem span : part.spans()) {
        if (ids.add(selfRef(span))) {
          spans.add(span);
        }
      }
    }

    return new Result(text, spans);
  }

  /** Joins the part texts, optionally skipping the empty ones, and merges their spans. */
  private Result join(List<Result> parts, String delimiter, boolean skipEmpty) {
    String text = parts.stream()
        .map(Result::text)
        .filter(partText -> !skipEmpty || !partText.isEmpty())
        .collect(Collectors.joining(delimiter));
    return of(text, parts);
  }

  private @Nullable NodeItem resolve(@Nullable RefItem ref) {
    return (ref != null) ? resolve(ref.getRef()) : null;
  }

  /** Resolves a JSON pointer such as {@code #/texts/3}; unknown references resolve to null. */
  private @Nullable NodeItem resolve(@Nullable String ref) {
    if (ref == null) {
      return null;
    }

    if (ref.equals(BODY_REF)) {
      return doc.getBody();
    }

    if (ref.equals("#/furniture")) {
      return doc.getFurniture();
    }

    String[] parts = ref.split("/");

    if ((parts.length != 3) || !parts[0].equals("#")) {
      return null;
    }

    int index;

    try {
      index = Integer.parseInt(parts[2]);
    }
    catch (NumberFormatException e) {
      return null;
    }

    List<? extends NodeItem> items = switch (parts[1]) {
      case "texts" ->
          doc.getTexts();
      case "groups" ->
          doc.getGroups();
      case "tracks" ->
          doc.getTracks();
      case "pictures" ->
          doc.getPictures();
      case "tables" ->
          doc.getTables();
      case "key_value_items" ->
          doc.getKeyValueItems();
      case "form_items" ->
          doc.getFormItems();
      case "field_regions" ->
          doc.getFieldRegions();
      case "field_items" ->
          doc.getFieldItems();
      default ->
          null;
    };
    return ((items != null) && (index >= 0) && (index < items.size())) ? items.get(index) : null;
  }

  private static boolean isGroup(@Nullable NodeItem item, GroupLabel label) {
    return (item instanceof GroupItem group) && (group.getLabel() == label);
  }

  private static String text(BaseTextItem item) {
    return (item.getText() != null) ? item.getText() : "";
  }

  private static <T> List<T> nonNull(@Nullable List<T> list) {
    return (list != null) ? list : List.of();
  }

  private static String selfRef(NodeItem item) {
    String ref = item.getSelfRef();
    return (ref != null) ? ref : "";
  }

  private static List<RefItem> children(NodeItem item) {
    return nonNull(item.getChildren());
  }

  private static ContentLayer layer(NodeItem item) {
    ContentLayer layer = item.getContentLayer();
    return (layer != null) ? layer : ContentLayer.BODY;
  }

  private static List<RefItem> captions(NodeItem item) {
    return (item instanceof FloatingItem floating) ? nonNull(floating.getCaptions()) : List.of();
  }

  private static List<RefItem> footnotes(NodeItem item) {
    return (item instanceof FloatingItem floating) ? nonNull(floating.getFootnotes()) : List.of();
  }

  /** Legacy annotations, which Python moves into the meta of pictures and tables on load. */
  private static List<Map<String, Object>> annotations(NodeItem item) {
    if (item instanceof PictureItem i) {
      return nonNull(i.getAnnotations());
    }

    if (item instanceof TableItem i) {
      return nonNull(i.getAnnotations());
    }

    return List.of();
  }
}
