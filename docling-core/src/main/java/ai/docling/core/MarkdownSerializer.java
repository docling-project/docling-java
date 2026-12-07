package ai.docling.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import ai.docling.core.DoclingDocument.BaseMeta;
import ai.docling.core.DoclingDocument.BaseTextItem;
import ai.docling.core.DoclingDocument.CodeItem;
import ai.docling.core.DoclingDocument.ContentLayer;
import ai.docling.core.DoclingDocument.DescriptionMetaField;
import ai.docling.core.DoclingDocument.DocItemLabel;
import ai.docling.core.DoclingDocument.FieldHeadingItem;
import ai.docling.core.DoclingDocument.FieldItem;
import ai.docling.core.DoclingDocument.FieldRegionItem;
import ai.docling.core.DoclingDocument.FieldValueItem;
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
import ai.docling.core.DoclingDocument.TextItem;
import ai.docling.core.DoclingDocument.TitleItem;
import ai.docling.core.DoclingDocument.TopicsMetaField;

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

  /** {@code DOCUMENT_TOKENS_EXPORT_LABELS} of Python docling-core: the labels exported by default. */
  private static final Set<String> EXPORT_LABELS = Set
      .of("title", "document_index", "section_header", "paragraph", "table", "picture", "formula", "checkbox_unselected", "checkbox_selected", "text", "list_item", "code", "reference", "page_header", "page_footer", "key_value_region", "empty_value", "field_region", "field_item", "field_key", "field_value", "field_heading", "field_hint", "marker", "handwritten_text", "track", "footnote", "caption", "form");

  private static final Set<String> SAFE_HYPERLINK_SCHEMES = Set.of("http", "https", "ftp", "ftps", "sftp", "mailto", "tel", "file");

  private static final String IMAGE_PLACEHOLDER = "<!-- image -->";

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
      List<Object> spans) {
    static final Result EMPTY = new Result("", List.of());
  }

  private final DoclingDocument doc;

  /** {@code true} for the Markdown export, {@code false} for the plain-text export. */
  private final boolean markdown;

  private final Set<String> captionsOfSomeItem;

  private final Set<String> footnotesOfSomeItem;

  private final Set<String> satelliteDescendants;

  private final Set<String> excludedRefs;

  /** For each list group, the position of each child in its children list, by the resolved child. */
  private final Map<GroupItem, Map<Object, Integer>> listChildPositions = new IdentityHashMap<>();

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
  private Result serialize(@Nullable Object item, Params params, Set<String> visited) {
    Object myItem = item != null ? item : doc.getBody();
    List<Result> parts = new ArrayList<>();

    if (myItem == doc.getBody()) {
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
    if (myItem instanceof GroupItem group && group.getLabel() == GroupLabel.LIST) {
      part = serializeList(group, params, visited);
    }
    else if (myItem instanceof GroupItem group && group.getLabel() == GroupLabel.INLINE) {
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
    else if (myItem instanceof GroupItem group) {
      part = join(getParts(group, params.withListLevel(0).withInlineScope(false), visited), "\n\n", true);
    }
    else if (myItem instanceof FieldRegionItem || myItem instanceof FieldItem) {
      part = Result.EMPTY;
    }
    else {
      part = of("<!-- missing-text -->", myItem);
    }
    parts.add(part);
    if (metaPart != null) {
      parts.add(metaPart);
    }
    return join(parts, "\n\n", true);
  }

  /** The serialized descendants of a node, like {@code DocSerializer.get_parts}. */
  private List<Result> getParts(@Nullable Object item, Params params, Set<String> visited) {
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
  private void walk(@Nullable Object root, boolean bodyOnly, boolean traversePictures, Consumer<Object> visitor) {
    walk(root, bodyOnly, traversePictures, visitor, new HashSet<>());
  }

  /**
   * {@code path} holds the refs of the nodes from the root of this walk down to {@code root}, so a
   * child that references one of its ancestors is reported instead of recursing forever.
   */
  private void walk(@Nullable Object root, boolean bodyOnly, boolean traversePictures, Consumer<Object> visitor, Set<String> path) {
    Object node = root != null ? root : doc.getBody();
    String nodeRef = selfRef(node);
    if (!path.add(nodeRef)) {
      throw new IllegalArgumentException("Cyclic child reference in document: " + nodeRef);
    }
    if (!bodyOnly || layer(node) == ContentLayer.BODY) {
      visitor.accept(node);
    }
    Set<String> allowedPictureRefs = null;
    if (node instanceof PictureItem picture) {
      allowedPictureRefs = new HashSet<>();
      for (RefItem caption : nonNull(picture.getCaptions())) {
        allowedPictureRefs.add(caption.getRef());
      }
    }
    for (RefItem childRef : children(node)) {
      Object child = resolve(childRef);
      if (child == null) {
        continue;
      }
      if (allowedPictureRefs != null && !traversePictures && !allowedPictureRefs.contains(selfRef(child))) {
        continue;
      }
      walk(child, bodyOnly, traversePictures, visitor, path);
    }
    path.remove(nodeRef);
  }

  /** Skips the content of captions, which their floating item serializes, like {@code _skip_in_walk}. */
  private boolean skipInWalk(Object node, @Nullable Object root) {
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
    walk(null, false, true, node -> {
      for (RefItem ref : captions ? captions(node) : footnotes(node)) {
        refs.add(ref.getRef());
      }
    });
    return refs;
  }

  private Set<String> satelliteDescendants() {
    Set<String> refs = new HashSet<>();
    for (String ref : captionsOfSomeItem) {
      Object caption = resolve(ref);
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
      if (!(node instanceof GroupItem) && (!EXPORT_LABELS.contains(label(node)) || layer(node) != ContentLayer.BODY)) {
        refs.add(selfRef(node));
      }
    });
    // rich cells own subtrees, which are excluded with their table
    for (TableItem table : nonNull(doc.getTables())) {
      if (refs.contains(selfRef(table)) || layer(table) != ContentLayer.BODY) {
        refs.add(selfRef(table));
        for (TableCell cell : table.getData() != null ? nonNull(table.getData().getTableCells()) : List.<TableCell>of()) {
          Object root = cell.getRef() != null ? resolve(cell.getRef()) : null;
          if (root != null) {
            walk(root, false, true, node -> refs.add(selfRef(node)));
          }
        }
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
      Object group = null;
      if (!myParts.isEmpty() && !p.text().isEmpty() && !p.spans().isEmpty()) {
        RefItem parent = parent(p.spans().get(0));
        Object resolved = parent != null ? resolve(parent) : null;
        if (isGroup(resolved, GroupLabel.INLINE)) {
          group = resolved;
        }
      }
      if (group != null) {
        // append to the last part; a group that is the child of a text item keeps the host separator
        RefItem hostRef = parent(group);
        Object host = hostRef != null ? resolve(hostRef) : null;
        String sepHost = host instanceof BaseTextItem hostText && !text(hostText).isEmpty() ? " " : "";
        Result last = myParts.remove(myParts.size() - 1);
        List<Object> spans = new ArrayList<>(last.spans());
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
      text.append(!partText.isEmpty() && partText.charAt(0) == ' ' ? partText : indent + partText);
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
    Object inlineChild = item.getChildren() != null && item.getChildren().size() == 1 ? resolve(item.getChildren().get(0)) : null;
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
    if (label == DocItemLabel.CHECKBOX_SELECTED || label == DocItemLabel.CHECKBOX_UNSELECTED) {
      String box = label == DocItemLabel.CHECKBOX_SELECTED ? "[x]" : "[ ]";
      // the syntax needs a space after the box, unless the text brings its own
      text = PyStrings.startsWithSpace(text) ? "- " + box + text : "- " + box + " " + text;
    }

    String textPart;
    if (item instanceof ListItem || item instanceof TitleItem || item instanceof SectionHeaderItem) {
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
    else if (item instanceof CodeItem) {
      if (markdown) {
        // inline items and all hyperlinks: format as code span
        boolean span = params.inlineScope() || item.getHyperlink() != null;
        textPart = span ? codeSpan(text) : codeBlock(text);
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
      else if (formula.getOrig() != null && !formula.getOrig().isEmpty()) {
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
    String marker = item.getMarker() != null ? item.getMarker() : "-";
    List<String> pieces = new ArrayList<>();
    // any Unicode letter or digit makes the original marker informative; bullet glyphs do not
    boolean caseAuto = marker.codePoints().anyMatch(PyStrings::isAlnum);
    boolean caseAlreadyValid = marker.equals("-") || marker.equals("*") || marker.equals("+") || NUMBERED_MARKER.matcher(marker).matches();

    if (!caseAlreadyValid) {
      String mdMarker = "-";
      Object listGroup = item.getParent() != null ? resolve(item.getParent()) : null;
      if (isGroup(listGroup, GroupLabel.LIST) && firstItemIsEnumerated((GroupItem) listGroup) && marker.isEmpty()) {
        // the position is a map lookup on the resolved children instead of a scan that resolves
        // every sibling; comparing the resolved children matches Python's child.resolve(doc) == item
        int pos = childPositions((GroupItem) listGroup).getOrDefault(item, -1);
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

  private Map<Object, Integer> childPositions(GroupItem group) {
    return listChildPositions.computeIfAbsent(group, g -> {
      Map<Object, Integer> positions = new IdentityHashMap<>();
      List<RefItem> children = g.getChildren();
      for (int i = 0; children != null && i < children.size(); i++) {
        Object child = resolve(children.get(i));
        if (child != null) {
          positions.putIfAbsent(child, i);
        }
      }
      return positions;
    });
  }

  private boolean firstItemIsEnumerated(GroupItem group) {
    List<RefItem> children = group.getChildren();
    return children != null && !children.isEmpty() && resolve(children.get(0)) instanceof ListItem first && first.isEnumerated();
  }

  private String formatHeading(String text, BaseTextItem item, boolean inTableCell) {
    if (!markdown || inTableCell) {
      return text;
    }
    int numHashes = 1;
    if (item instanceof SectionHeaderItem header) {
      numHashes = Math.min((header.getLevel() != null ? header.getLevel() : 1) + 1, 6);
    }
    return "#".repeat(numHashes) + " " + text;
  }

  /** Single newlines become GFM hard line breaks; paragraph breaks stay. */
  private String mdLineBreaks(String text) {
    if (!markdown) {
      return text;
    }
    String[] paragraphs = text.split("\n\n", -1);
    for (int i = 0; i < paragraphs.length; i++) {
      paragraphs[i] = paragraphs[i].replace("\n", "  \n");
    }
    return String.join("\n\n", paragraphs);
  }

  /** Headings cannot span lines in Markdown. */
  private String headingLineBreaks(String text) {
    return markdown ? text.replace("\n", " ") : text;
  }

  private static int longestBacktickRun(String text) {
    int max = 0;
    Matcher m = BACKTICK_RUN.matcher(text);
    while (m.find()) {
      max = Math.max(max, m.end() - m.start());
    }
    return max;
  }

  private static String codeSpan(String text) {
    String ticks = "`".repeat(longestBacktickRun(text) + 1);
    String normalized = text.replace("\r\n", "\n").replace("\r", "\n").replace("\n", " ");
    boolean needsSpacePadding = normalized.startsWith(" ") && normalized.endsWith(" ") && !normalized.replace(" ", "").isEmpty();
    String pad = text.startsWith("`") || text.endsWith("`") || needsSpacePadding ? " " : "";
    return ticks + pad + text + pad + ticks;
  }

  private static String codeBlock(String text) {
    String fence = "`".repeat(Math.max(3, longestBacktickRun(text) + 1));
    return fence + "\n" + text + "\n" + fence;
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
      List<List<TableCell>> grid = MarkdownTables.grid(item.getData());
      List<List<String>> rows = new ArrayList<>();
      Map<String, String> richTexts = new HashMap<>();
      for (List<TableCell> row : grid) {
        List<String> renderedRow = new ArrayList<>();
        for (TableCell cell : row) {
          String cellText;
          if (cell.getRef() != null) {
            String key = MarkdownTables.intValue(cell.getStartRowOffsetIdx()) + "," + MarkdownTables.intValue(cell.getStartColOffsetIdx());
            cellText = richTexts.get(key);
            if (cellText == null) {
              Object refItem = resolve(cell.getRef());
              cellText = refItem != null ? serialize(refItem, Params.DEFAULT.withInTableCell(true).withNestedInTable(true), visited).text() : "";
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
      String tableText = rows.isEmpty() ? "" : MarkdownTables.render(rows, MarkdownTables.countHeaderRows(item.getData(), grid));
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
  private Result serializeCaptions(Object item, Params params, Set<String> visited, boolean freshVisitedPerCaption) {
    List<Result> results = new ArrayList<>();
    for (RefItem ref : captions(item)) {
      Object caption = resolve(ref);
      if (!(caption instanceof BaseTextItem captionItem) || layer(caption) != ContentLayer.BODY || excludedRefs.contains(selfRef(caption))) {
        continue;
      }
      List<Result> parts = new ArrayList<>();
      parts.add(of(postProcess(text(captionItem), true, true, null, null), caption));
      parts.addAll(getParts(caption, params.withListLevel(0).withInlineScope(true), freshVisitedPerCaption ? new HashSet<>() : visited));
      results.add(join(parts, " ", true));
    }
    return join(results, " ", false);
  }

  /** The footnotes of a floating item, one paragraph each. */
  private Result serializeFootnotes(Object item) {
    List<Result> results = new ArrayList<>();
    for (RefItem ref : footnotes(item)) {
      Object footnote = resolve(ref);
      if (footnote instanceof BaseTextItem footnoteItem && !excludedRefs.contains(selfRef(footnote))) {
        results.add(of(text(footnoteItem), footnote));
      }
    }
    String text = join(results, "\n\n", false).text();
    return new Result(postProcess(text, true, true, null, null), join(results, "", false).spans());
  }

  private void markSubtreeVisited(Object item, Set<String> visited) {
    visited.add(selfRef(item));
    for (RefItem childRef : children(item)) {
      Object child = resolve(childRef);
      if (child != null) {
        markSubtreeVisited(child, visited);
      }
    }
  }

  /** All text of a subtree, with nested tables flattened, like {@code _collect_subtree_text}. */
  private String collectSubtreeText(Object item) {
    List<String> parts = new ArrayList<>();
    if (item instanceof TableItem table) {
      if (excludedRefs.contains(selfRef(table))) {
        return "";
      }
      Set<String> seenRichOrigins = new HashSet<>();
      for (List<TableCell> row : MarkdownTables.grid(table.getData())) {
        for (TableCell cell : row) {
          String cellText;
          if (cell.getRef() != null) {
            String origin = MarkdownTables.intValue(cell.getStartRowOffsetIdx()) + "," + MarkdownTables.intValue(cell.getStartColOffsetIdx());
            if (!seenRichOrigins.add(origin)) {
              continue;
            }
            Object refItem = resolve(cell.getRef());
            cellText = refItem != null ? collectSubtreeText(refItem) : "";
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
    if (item instanceof BaseTextItem textItem && !excludedRefs.contains(selfRef(item)) && !text(textItem).isEmpty()) {
      parts.add(text(textItem));
    }
    for (RefItem childRef : children(item)) {
      Object child = resolve(childRef);
      if (child != null) {
        String childText = collectSubtreeText(child);
        if (!childText.isEmpty()) {
          parts.add(childText);
        }
      }
    }
    // inline runs carry their own boundary whitespace
    return String.join(isGroup(item, GroupLabel.INLINE) ? "" : " ", parts);
  }

  // ---------------------------------------------------------------------------------------------
  // meta
  // ---------------------------------------------------------------------------------------------

  private boolean hasMeta(Object item) {
    return meta(item) != null || !annotations(item).isEmpty();
  }

  /**
   * The meta of an item, one paragraph per field, like {@code MarkdownMetaSerializer}. Legacy
   * picture and table annotations count as the meta fields Python migrates them to on load.
   * Custom fields and the language, entities and code fields are not rendered.
   */
  private Result serializeMeta(Object item) {
    boolean isDocItem = !(item instanceof GroupItem);
    if (excludedRefs.contains(selfRef(item))) {
      return isDocItem ? of("", item) : Result.EMPTY;
    }
    Object meta = meta(item);
    List<Map<String, Object>> annotations = annotations(item);
    List<String> texts = new ArrayList<>();

    if (meta instanceof BaseMeta base) {
      addMetaText(texts, summary(base.getSummary()));
      addMetaText(texts, values(base.getKeywords()));
      addMetaText(texts, values(base.getTopics()));
    }
    else if (meta instanceof FloatingMeta floating) {
      addMetaText(texts, summary(floating.getSummary()));
      addMetaText(texts, values(floating.getKeywords()));
      addMetaText(texts, values(floating.getTopics()));
      addMetaText(texts, description(floating.getDescription(), annotations));
    }
    else if (meta instanceof PictureMeta picture) {
      addMetaText(texts, summary(picture.getSummary()));
      addMetaText(texts, values(picture.getKeywords()));
      addMetaText(texts, values(picture.getTopics()));
      addMetaText(texts, description(picture.getDescription(), annotations));
      addMetaText(texts, classification(picture.getClassification(), annotations));
      addMetaText(texts, molecule(picture.getMolecule(), annotations));
      addMetaText(texts, tabularChart(picture.getTabularChart(), annotations));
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
    if (text != null && !text.isEmpty()) {
      texts.add(text);
    }
  }

  private static @Nullable String summary(@Nullable SummaryMetaField field) {
    return field != null ? field.getText() : null;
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
    return annotation != null && annotation.get("text") instanceof String text ? text : null;
  }

  private static @Nullable String classification(@Nullable PictureClassificationMetaField field, List<Map<String, Object>> annotations) {
    String className = null;
    if (field != null) {
      PictureClassificationPrediction main = null;
      Double maxConfidence = null;
      for (PictureClassificationPrediction prediction : nonNull(field.getPredictions())) {
        if (main == null) {
          main = prediction;
        }
        Double confidence = prediction.getConfidence();
        if (confidence != null && (maxConfidence == null || confidence > maxConfidence)) {
          main = prediction;
          maxConfidence = confidence;
        }
      }
      className = main != null ? main.getClassName() : null;
    }
    else {
      Map<String, Object> annotation = firstAnnotation(annotations, "classification");
      if (annotation != null && annotation.get("predicted_classes") instanceof List<?> predictions) {
        Object main = null;
        Double maxConfidence = null;
        for (Object prediction : predictions) {
          if (main == null) {
            main = prediction;
          }
          if (prediction instanceof Map<?, ?> map && map.get("confidence") instanceof Number number && (maxConfidence == null || number.doubleValue() > maxConfidence)) {
            main = prediction;
            maxConfidence = number.doubleValue();
          }
        }
        if (main instanceof Map<?, ?> map && map.get("class_name") instanceof String name) {
          className = name;
        }
      }
    }
    if (className == null) {
      return null;
    }
    return PyStrings.capitalize(className.replace("__", "_").replace("_", " "));
  }

  private static @Nullable String molecule(@Nullable MoleculeMetaField field, List<Map<String, Object>> annotations) {
    if (field != null) {
      return field.getSmi();
    }
    Map<String, Object> annotation = firstAnnotation(annotations, "molecule_data");
    return annotation != null && annotation.get("smi") instanceof String smi ? smi : null;
  }

  private static @Nullable String tabularChart(@Nullable TabularChartMetaField field, List<Map<String, Object>> annotations) {
    TableData data = null;
    if (field != null) {
      data = field.getChartData();
    }
    else {
      Map<String, Object> annotation = firstAnnotation(annotations, "tabular_chart_data");
      if (annotation != null && annotation.get("chart_data") instanceof Map<?, ?> chartData) {
        data = MarkdownTables.tableDataFromMap(chartData);
      }
    }
    if (data == null) {
      return null;
    }
    // like exporting the chart data as a table of its own document
    List<List<TableCell>> grid = MarkdownTables.grid(data);
    List<List<String>> rows = new ArrayList<>();
    for (List<TableCell> row : grid) {
      List<String> renderedRow = new ArrayList<>();
      for (TableCell cell : row) {
        renderedRow.add(MarkdownTables.text(cell).replace("\n", " ").replace("|", "&#124;"));
      }
      rows.add(renderedRow);
    }
    String text = rows.isEmpty() ? "" : PyStrings.strip(MarkdownTables.render(rows, MarkdownTables.countHeaderRows(data, grid)));
    return text.isEmpty() ? null : text;
  }

  private static @Nullable Map<String, Object> firstAnnotation(List<Map<String, Object>> annotations, String kind) {
    for (Map<String, Object> annotation : annotations) {
      if (annotation != null && kind.equals(annotation.get("kind"))) {
        return annotation;
      }
    }
    return null;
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
    if (formatting != null && markdown) {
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
    if (hyperlink != null && markdown) {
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
        return m.group(1) + "/" + (m.group(2) != null ? m.group(2) : "");
      }
      return hyperlink;
    }
    String root = hyperlink.startsWith("//") && !hyperlink.startsWith("///") ? "//" :
        hyperlink.startsWith("/") ? "/" :
        "";
    List<String> segments = new ArrayList<>();
    for (String segment : hyperlink.split("/")) {
      if (!segment.isEmpty() && !segment.equals(".")) {
        segments.add(segment);
      }
    }
    String path = root + String.join("/", segments);
    return path.isEmpty() ? "." : path;
  }

  /** Whether a hyperlink is relative or uses an allowlisted scheme, like {@code is_safe_hyperlink}. */
  static boolean isSafeHyperlink(String uri) {
    String cleaned = URI_IGNORED_CHARS.matcher(uri).replaceAll("");
    int start = 0;
    while (start < cleaned.length() && cleaned.charAt(start) <= 0x20) {
      start++;
    }
    Matcher m = URI_SCHEME.matcher(cleaned.substring(start));
    if (!m.lookingAt()) {
      return true;
    }
    String scheme = m.group(1).toLowerCase(Locale.ROOT);
    return scheme.length() == 1 || SAFE_HYPERLINK_SCHEMES.contains(scheme);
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

  private static Result of(String text, Object docItem) {
    return new Result(text, docItem instanceof GroupItem ? List.of() : List.of(docItem));
  }

  /** A result made of parts, with their spans merged, like {@code create_ser_result}. */
  private Result of(String text, List<Result> parts) {
    Set<String> ids = new HashSet<>();
    List<Object> spans = new ArrayList<>();
    for (Result part : parts) {
      for (Object span : part.spans()) {
        if (ids.add(selfRef(span))) {
          spans.add(span);
        }
      }
    }
    return new Result(text, spans);
  }

  /** Joins the part texts, optionally skipping the empty ones, and merges their spans. */
  private Result join(List<Result> parts, String delimiter, boolean skipEmpty) {
    List<String> texts = new ArrayList<>(parts.size());
    for (Result part : parts) {
      if (!skipEmpty || !part.text().isEmpty()) {
        texts.add(part.text());
      }
    }
    return of(String.join(delimiter, texts), parts);
  }

  private @Nullable Object resolve(@Nullable RefItem ref) {
    return ref != null ? resolve(ref.getRef()) : null;
  }

  /** Resolves a JSON pointer such as {@code #/texts/3}; unknown references resolve to null. */
  private @Nullable Object resolve(@Nullable String ref) {
    if (ref == null) {
      return null;
    }
    if (ref.equals("#/body")) {
      return doc.getBody();
    }
    if (ref.equals("#/furniture")) {
      return doc.getFurniture();
    }
    String[] parts = ref.split("/");
    if (parts.length != 3 || !parts[0].equals("#")) {
      return null;
    }
    int index;
    try {
      index = Integer.parseInt(parts[2]);
    }
    catch (NumberFormatException e) {
      return null;
    }
    List<?> items = switch (parts[1]) {
      case "texts" ->
          doc.getTexts();
      case "groups" ->
          doc.getGroups();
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
    return items != null && index >= 0 && index < items.size() ? items.get(index) : null;
  }

  private static boolean isGroup(@Nullable Object item, GroupLabel label) {
    return item instanceof GroupItem group && group.getLabel() == label;
  }

  private static String text(BaseTextItem item) {
    return item.getText() != null ? item.getText() : "";
  }

  private static <T> List<T> nonNull(@Nullable List<T> list) {
    return list != null ? list : List.of();
  }

  private static String selfRef(Object item) {
    String ref = null;
    if (item instanceof GroupItem i) {
      ref = i.getSelfRef();
    }
    else if (item instanceof BaseTextItem i) {
      ref = i.getSelfRef();
    }
    else if (item instanceof PictureItem i) {
      ref = i.getSelfRef();
    }
    else if (item instanceof TableItem i) {
      ref = i.getSelfRef();
    }
    else if (item instanceof KeyValueItem i) {
      ref = i.getSelfRef();
    }
    else if (item instanceof FormItem i) {
      ref = i.getSelfRef();
    }
    else if (item instanceof FieldRegionItem i) {
      ref = i.getSelfRef();
    }
    else if (item instanceof FieldItem i) {
      ref = i.getSelfRef();
    }
    return ref != null ? ref : "";
  }

  private static @Nullable RefItem parent(Object item) {
    if (item instanceof GroupItem i) {
      return i.getParent();
    }
    if (item instanceof BaseTextItem i) {
      return i.getParent();
    }
    if (item instanceof PictureItem i) {
      return i.getParent();
    }
    if (item instanceof TableItem i) {
      return i.getParent();
    }
    if (item instanceof KeyValueItem i) {
      return i.getParent();
    }
    if (item instanceof FormItem i) {
      return i.getParent();
    }
    if (item instanceof FieldRegionItem i) {
      return i.getParent();
    }
    if (item instanceof FieldItem i) {
      return i.getParent();
    }
    return null;
  }

  private static List<RefItem> children(Object item) {
    List<RefItem> children = null;
    if (item instanceof GroupItem i) {
      children = i.getChildren();
    }
    else if (item instanceof BaseTextItem i) {
      children = i.getChildren();
    }
    else if (item instanceof PictureItem i) {
      children = i.getChildren();
    }
    else if (item instanceof TableItem i) {
      children = i.getChildren();
    }
    else if (item instanceof KeyValueItem i) {
      children = i.getChildren();
    }
    else if (item instanceof FormItem i) {
      children = i.getChildren();
    }
    else if (item instanceof FieldRegionItem i) {
      children = i.getChildren();
    }
    else if (item instanceof FieldItem i) {
      children = i.getChildren();
    }
    return nonNull(children);
  }

  private static ContentLayer layer(Object item) {
    ContentLayer layer = null;
    if (item instanceof GroupItem i) {
      layer = i.getContentLayer();
    }
    else if (item instanceof BaseTextItem i) {
      layer = i.getContentLayer();
    }
    else if (item instanceof PictureItem i) {
      layer = i.getContentLayer();
    }
    else if (item instanceof TableItem i) {
      layer = i.getContentLayer();
    }
    else if (item instanceof KeyValueItem i) {
      layer = i.getContentLayer();
    }
    else if (item instanceof FormItem i) {
      layer = i.getContentLayer();
    }
    else if (item instanceof FieldRegionItem i) {
      layer = i.getContentLayer();
    }
    else if (item instanceof FieldItem i) {
      layer = i.getContentLayer();
    }
    return layer != null ? layer : ContentLayer.BODY;
  }

  /** The label of a document item, as in the JSON. */
  private static String label(Object item) {
    if (item instanceof BaseTextItem i) {
      return labelName(i.getLabel(), "text");
    }
    if (item instanceof PictureItem i) {
      return i.getLabel() != null ? i.getLabel() : "picture";
    }
    if (item instanceof TableItem i) {
      return i.getLabel() != null ? i.getLabel() : "table";
    }
    if (item instanceof KeyValueItem i) {
      return i.getLabel() != null ? i.getLabel() : "key_value_region";
    }
    if (item instanceof FormItem i) {
      return i.getLabel() != null ? i.getLabel() : "form";
    }
    if (item instanceof FieldRegionItem i) {
      return labelName(i.getLabel(), "field_region");
    }
    if (item instanceof FieldItem i) {
      return labelName(i.getLabel(), "field_item");
    }
    return "";
  }

  private static String labelName(@Nullable DocItemLabel label, String fallback) {
    return label != null ? label.name().toLowerCase(Locale.ROOT) : fallback;
  }

  private static List<RefItem> captions(Object item) {
    if (item instanceof CodeItem i) {
      return nonNull(i.getCaptions());
    }
    if (item instanceof PictureItem i) {
      return nonNull(i.getCaptions());
    }
    if (item instanceof TableItem i) {
      return nonNull(i.getCaptions());
    }
    if (item instanceof KeyValueItem i) {
      return nonNull(i.getCaptions());
    }
    if (item instanceof FormItem i) {
      return nonNull(i.getCaptions());
    }
    return List.of();
  }

  private static List<RefItem> footnotes(Object item) {
    if (item instanceof CodeItem i) {
      return nonNull(i.getFootnotes());
    }
    if (item instanceof PictureItem i) {
      return nonNull(i.getFootnotes());
    }
    if (item instanceof TableItem i) {
      return nonNull(i.getFootnotes());
    }
    if (item instanceof KeyValueItem i) {
      return nonNull(i.getFootnotes());
    }
    if (item instanceof FormItem i) {
      return nonNull(i.getFootnotes());
    }
    return List.of();
  }

  private static @Nullable Object meta(Object item) {
    if (item instanceof GroupItem i) {
      return i.getMeta();
    }
    if (item instanceof TitleItem i) {
      return i.getMeta();
    }
    if (item instanceof SectionHeaderItem i) {
      return i.getMeta();
    }
    if (item instanceof FieldHeadingItem i) {
      return i.getMeta();
    }
    if (item instanceof ListItem i) {
      return i.getMeta();
    }
    if (item instanceof CodeItem i) {
      return i.getMeta();
    }
    if (item instanceof FormulaItem i) {
      return i.getMeta();
    }
    if (item instanceof TextItem i) {
      return i.getMeta();
    }
    if (item instanceof FieldValueItem i) {
      return i.getMeta();
    }
    if (item instanceof PictureItem i) {
      return i.getMeta();
    }
    if (item instanceof TableItem i) {
      return i.getMeta();
    }
    if (item instanceof KeyValueItem i) {
      return i.getMeta();
    }
    if (item instanceof FormItem i) {
      return i.getMeta();
    }
    if (item instanceof FieldRegionItem i) {
      return i.getMeta();
    }
    if (item instanceof FieldItem i) {
      return i.getMeta();
    }
    return null;
  }

  /** Legacy annotations, which Python moves into the meta of pictures and tables on load. */
  private static List<Map<String, Object>> annotations(Object item) {
    if (item instanceof PictureItem i) {
      return nonNull(i.getAnnotations());
    }
    if (item instanceof TableItem i) {
      return nonNull(i.getAnnotations());
    }
    return List.of();
  }
}
