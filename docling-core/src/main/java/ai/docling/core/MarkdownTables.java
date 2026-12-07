package ai.docling.core;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import ai.docling.core.DoclingDocument.TableCell;
import ai.docling.core.DoclingDocument.TableData;

/**
 * Table helpers for the Markdown export: the cell grid and column header detection of Python
 * docling-core's {@code TableData}, and the {@code github} table format of Python's
 * {@code tabulate}, which docling-core uses to print tables.
 */
final class MarkdownTables {

  /** Joins the cells of a stacked column header into a single Markdown header row. */
  static final String HEADER_ROW_SEPARATOR = " - ";

  private static final int MIN_PADDING = 2;

  private static final Pattern ANSI_CODES = Pattern
      .compile("(?U)\\x1b\\[[\\x30-\\x3f]*[\\x20-\\x2f]*[\\x40-\\x7e]" + "|\\x1b\\]8;(\\w+=\\w+:?)*;([^\\x1b]+)\\x1b\\\\([^\\x1b]+)\\x1b\\]8;;\\x1b\\\\");

  private static final Pattern THOUSANDS_NUMBER = Pattern
      .compile("(?:[+-]?[0-9]{1,3}(?:,[0-9]{3})*(?:\\.[0-9]*)?|(?:\\.[0-9]+)?)\\n?");

  private static final Pattern PY_INT = Pattern.compile("[+-]?\\p{Nd}(?:_?\\p{Nd})*+");

  private static final Pattern PY_FLOAT = Pattern
      .compile("[+-]?(?:(?:\\p{Nd}(?:_?\\p{Nd})*+)(?:\\.(?:\\p{Nd}(?:_?\\p{Nd})*+)?)?" + "|\\.\\p{Nd}(?:_?\\p{Nd})*+)(?:[eE][+-]?\\p{Nd}(?:_?\\p{Nd})*+)?");

  private static final Pattern PY_FLOAT_SPECIAL = Pattern.compile("(?i)[+-]?(?:inf|infinity|nan)");

  private enum ColumnType {
    NONE,
    BOOL,
    INT,
    FLOAT,
    STR
  }

  private MarkdownTables() {
  }

  /**
   * The table as a full grid of rows, where a spanning cell is repeated in every slot it covers
   * and empty slots hold an empty cell, like {@code TableData.grid} in Python.
   */
  static List<List<TableCell>> grid(@Nullable TableData data) {
    if (data == null) {
      return List.of();
    }
    int numRows = Math.max(intValue(data.getNumRows()), 0);
    int numCols = Math.max(intValue(data.getNumCols()), 0);
    List<List<TableCell>> grid = new ArrayList<>(numRows);
    for (int i = 0; i < numRows; i++) {
      List<TableCell> row = new ArrayList<>(numCols);
      for (int j = 0; j < numCols; j++) {
        row.add(TableCell.builder()
            .text("")
            .startRowOffsetIdx(i)
            .endRowOffsetIdx(i + 1)
            .startColOffsetIdx(j)
            .endColOffsetIdx(j + 1)
            .build());
      }
      grid.add(row);
    }
    for (TableCell cell : cells(data)) {
      for (int i = Math.min(intValue(cell.getStartRowOffsetIdx()), numRows); i < Math
          .min(intValue(cell.getEndRowOffsetIdx()), numRows); i++) {
        for (int j = Math.min(intValue(cell.getStartColOffsetIdx()), numCols); j < Math
            .min(intValue(cell.getEndColOffsetIdx()), numCols); j++) {
          if (i >= 0 && j >= 0) {
            grid.get(i).set(j, cell);
          }
        }
      }
    }
    return grid;
  }

  /**
   * The number of leading grid rows that form the Markdown column header, like
   * {@code _count_header_rows} in Python docling-core.
   */
  static int countHeaderRows(@Nullable TableData data, List<List<TableCell>> grid) {
    int numHeaders = countColumnHeaderRows(data, grid);
    if (numHeaders == 0 && !grid.isEmpty()) {
      for (List<TableCell> row : grid.subList(1, grid.size())) {
        for (TableCell cell : row) {
          if (cell.isColumnHeader()) {
            return 0;
          }
        }
      }
      return 1;
    }
    return numHeaders;
  }

  private static int countColumnHeaderRows(@Nullable TableData data, List<List<TableCell>> grid) {
    List<TableCell> tableCells = data != null ? cells(data) : List.of();
    int firstCol = 0;
    if (!tableCells.isEmpty()) {
      firstCol = Integer.MAX_VALUE;
      for (TableCell cell : tableCells) {
        firstCol = Math.min(firstCol, intValue(cell.getStartColOffsetIdx()));
      }
    }
    boolean leadingColFlaggedBelow = false;
    for (int rowIdx = 1; rowIdx < grid.size(); rowIdx++) {
      for (TableCell cell : grid.get(rowIdx)) {
        if (cell.isColumnHeader() && intValue(cell.getStartColOffsetIdx()) == firstCol && intValue(cell.getStartRowOffsetIdx()) == rowIdx) {
          leadingColFlaggedBelow = true;
        }
      }
    }
    int numHeaders = 0;
    for (int rowIdx = 0; rowIdx < grid.size(); rowIdx++) {
      boolean anyHeader = false;
      boolean carriesBodyText = false;
      for (TableCell cell : grid.get(rowIdx)) {
        if (intValue(cell.getStartRowOffsetIdx()) != rowIdx) {
          continue;
        }
        anyHeader |= cell.isColumnHeader();
        if ((rowIdx > 0 || leadingColFlaggedBelow) && !cell.isColumnHeader() && !PyStrings.strip(text(cell)).isEmpty() && intValue(cell.getStartColOffsetIdx()) != firstCol) {
          carriesBodyText = true;
        }
      }
      if (!anyHeader || carriesBodyText) {
        break;
      }
      numHeaders++;
    }
    return numHeaders;
  }

  /**
   * Collapses stacked header rows into the single header row GFM allows, dropping consecutive
   * duplicates per column.
   */
  static List<String> flattenHeaderRows(List<List<String>> headerRows, int numCols) {
    List<String> flattened = new ArrayList<>(numCols);
    for (int colIdx = 0; colIdx < numCols; colIdx++) {
      List<String> parts = new ArrayList<>();
      for (List<String> row : headerRows) {
        String text = colIdx < row.size() ? row.get(colIdx) : "";
        if (!text.isEmpty() && (parts.isEmpty() || !parts.get(parts.size() - 1).equals(text))) {
          parts.add(text);
        }
      }
      flattened.add(String.join(HEADER_ROW_SEPARATOR, parts));
    }
    return flattened;
  }

  /**
   * Renders already escaped cell texts as a Markdown table: header rows are flattened into one
   * and numeric columns are right-aligned.
   */
  static String render(List<List<String>> rows, int numHeaders) {
    if (rows.isEmpty()) {
      return "";
    }
    int numCols = rows.get(0).size();
    List<String> header = flattenHeaderRows(rows.subList(0, Math.min(numHeaders, rows.size())), numCols);
    List<List<String>> body = rows.subList(Math.min(numHeaders, rows.size()), rows.size());
    List<String> colAlign = null;
    if (!body.isEmpty()) {
      colAlign = new ArrayList<>(numCols);
      for (int colIdx = 0; colIdx < numCols; colIdx++) {
        List<String> values = new ArrayList<>(body.size());
        for (List<String> row : body) {
          values.add(colIdx < row.size() ? row.get(colIdx) : "");
        }
        ColumnType type = columnType(values);
        colAlign.add(type == ColumnType.INT || type == ColumnType.FLOAT ? "right" : "left");
      }
    }
    return tabulate(body, header, colAlign);
  }

  /**
   * Port of {@code tabulate(rows, headers=headers, tablefmt="github", disable_numparse=True,
   * colalign=colAlign)} for single-line cells.
   */
  static String tabulate(List<List<String>> rows, List<String> headers, @Nullable List<String> colAlign) {
    int numCols = rows.isEmpty() ? 0 : rows.get(0).size();
    if (numCols == 0) {
      // a table without columns prints nothing; with headers only, the headers are the columns
      if (headers.isEmpty() || !rows.isEmpty()) {
        return "";
      }
    }

    StringBuilder plain = new StringBuilder();
    for (String h : headers) {
      plain.append(h).append('\t');
    }
    for (List<String> row : rows) {
      for (String cell : row) {
        plain.append(cell).append('\t');
      }
    }
    boolean hasInvisible = ANSI_CODES.matcher(plain).find();

    List<List<String>> cols = new ArrayList<>(numCols);
    List<String> aligns = new ArrayList<>(numCols);
    for (int c = 0; c < numCols; c++) {
      List<String> col = new ArrayList<>(rows.size());
      for (List<String> row : rows) {
        col.add(c < row.size() ? row.get(c) : "");
      }
      cols.add(col);
      // without number parsing every column is a text column
      aligns.add(colAlign != null && c < colAlign.size() ? colAlign.get(c) : "left");
    }

    List<Integer> minWidths = new ArrayList<>(numCols);
    for (int c = 0; c < numCols; c++) {
      minWidths.add(headers.isEmpty() ? 0 : width(headers.get(c), hasInvisible) + MIN_PADDING);
    }
    for (int c = 0; c < numCols; c++) {
      cols.set(c, alignColumn(cols.get(c), aligns.get(c), minWidths.get(c), hasInvisible));
    }

    List<String> alignedHeaders = new ArrayList<>(headers.size());
    List<Integer> colWidths = new ArrayList<>();
    if (!headers.isEmpty()) {
      List<List<String>> tCols = cols.isEmpty() ? Collections.nCopies(headers.size(), List.of("")) : cols;
      for (int c = 0; c < headers.size(); c++) {
        String alignment = aligns.isEmpty() ? "left" : aligns.get(c);
        int minWidth = cols.isEmpty() ? width(headers.get(c), hasInvisible) + MIN_PADDING : minWidths.get(c);
        for (String cell : tCols.get(c)) {
          minWidth = Math.max(minWidth, width(cell, hasInvisible));
        }
        colWidths.add(minWidth);
        alignedHeaders.add(alignHeader(headers.get(c), alignment, minWidth, width(headers.get(c), hasInvisible)));
      }
    }
    else {
      for (List<String> col : cols) {
        int w = Integer.MIN_VALUE;
        for (String cell : col) {
          w = Math.max(w, width(cell, hasInvisible));
        }
        colWidths.add(w);
      }
    }

    List<String> lines = new ArrayList<>();
    if (!alignedHeaders.isEmpty()) {
      lines.add(buildRow(alignedHeaders));
      StringBuilder line = new StringBuilder("|");
      for (int c = 0; c < colWidths.size(); c++) {
        if (c > 0) {
          line.append('|');
        }
        line.append("-".repeat(Math.max(colWidths.get(c) + 2, 0)));
      }
      lines.add(PyStrings.rstrip(line.append('|').toString()));
    }
    for (int r = 0; r < rows.size(); r++) {
      List<String> cells = new ArrayList<>(numCols);
      for (List<String> col : cols) {
        cells.add(col.get(r));
      }
      lines.add(buildRow(cells));
    }
    return String.join("\n", lines);
  }

  private static String buildRow(List<String> cells) {
    StringBuilder row = new StringBuilder("|");
    for (int c = 0; c < cells.size(); c++) {
      if (c > 0) {
        row.append('|');
      }
      row.append(' ').append(cells.get(c)).append(' ');
    }
    return PyStrings.rstrip(row.append('|').toString());
  }

  private static List<String> alignColumn(List<String> strings, String alignment, int minWidth, boolean hasInvisible) {
    List<String> stripped = new ArrayList<>(strings.size());
    for (String s : strings) {
      stripped.add(PyStrings.strip(s));
    }
    int maxWidth = minWidth;
    List<Integer> widths = new ArrayList<>(stripped.size());
    for (String s : stripped) {
      int w = width(s, hasInvisible);
      widths.add(w);
      maxWidth = Math.max(maxWidth, w);
    }
    List<String> padded = new ArrayList<>(stripped.size());
    for (int i = 0; i < stripped.size(); i++) {
      String s = stripped.get(i);
      int target = maxWidth - (widths.get(i) - PyStrings.len(s));
      padded.add("right".equals(alignment) ? padLeft(target, s) : padRight(target, s));
    }
    return padded;
  }

  private static String alignHeader(String header, String alignment, int width, int visibleWidth) {
    int target = width + (PyStrings.len(header) - visibleWidth);
    if ("left".equals(alignment)) {
      return padRight(target, header);
    }
    if (alignment.isEmpty()) {
      return header;
    }
    return padLeft(target, header);
  }

  private static String padLeft(int width, String s) {
    int missing = width - PyStrings.len(s);
    return missing > 0 ? " ".repeat(missing) + s : s;
  }

  private static String padRight(int width, String s) {
    int missing = width - PyStrings.len(s);
    return missing > 0 ? s + " ".repeat(missing) : s;
  }

  private static int width(String s, boolean hasInvisible) {
    return WcWidth.width(hasInvisible ? stripAnsi(s) : s);
  }

  private static String stripAnsi(String s) {
    Matcher m = ANSI_CODES.matcher(s);
    StringBuilder sb = new StringBuilder();
    while (m.find()) {
      String linkText = m.group(3);
      m.appendReplacement(sb, Matcher.quoteReplacement(linkText != null ? linkText : ""));
    }
    m.appendTail(sb);
    return sb.toString();
  }

  /**
   * The least generic type of a column, like {@code tabulate._column_type}.
   */
  private static ColumnType columnType(List<String> values) {
    ColumnType result = ColumnType.BOOL;
    for (String value : values) {
      ColumnType type = type(value);
      if (type.ordinal() > result.ordinal()) {
        result = type;
      }
    }
    return result;
  }

  private static ColumnType type(String value) {
    String s = stripAnsi(value);
    if (s.isEmpty()) {
      return ColumnType.NONE;
    }
    if (s.equals("True") || s.equals("False")) {
      return ColumnType.BOOL;
    }
    boolean thousands = THOUSANDS_NUMBER.matcher(s).matches();
    if (isInt(s) || (thousands && !s.contains("."))) {
      return ColumnType.INT;
    }
    if (isNumber(s) || thousands) {
      return ColumnType.FLOAT;
    }
    return ColumnType.STR;
  }

  /**
   * Python's default {@code sys.get_int_max_str_digits()}: converting a string with more decimal
   * digits to an {@code int} raises {@code ValueError}.
   */
  private static final int PY_INT_MAX_STR_DIGITS = 4300;

  /**
   * Whether Python's {@code int(s)} accepts the string. Python 3.11+ rejects strings with more than
   * 4300 decimal digits, so tabulate does not treat such cells as integers.
   */
  private static boolean isInt(String s) {
    String stripped = PyStrings.strip(s);
    return PY_INT.matcher(stripped).matches() && stripped.codePoints().filter(Character::isDigit).count() <= PY_INT_MAX_STR_DIGITS;
  }

  /**
   * Whether Python's {@code float(s)} accepts the string without overflowing (the literals
   * {@code inf}, {@code -inf} and {@code nan} excepted), like {@code tabulate._isnumber}.
   */
  private static boolean isNumber(String s) {
    String stripped = PyStrings.strip(s);
    if (PY_FLOAT_SPECIAL.matcher(stripped).matches()) {
      String lower = s.toLowerCase(Locale.ROOT);
      return lower.equals("inf") || lower.equals("-inf") || lower.equals("nan");
    }
    if (!PY_FLOAT.matcher(stripped).matches()) {
      return false;
    }
    StringBuilder ascii = new StringBuilder(stripped.length());
    stripped.codePoints().forEach(cp -> {
      if (cp != '_') {
        ascii.append(Character.isDigit(cp) ? (char) ('0' + Character.digit(cp, 10)) : (char) cp);
      }
    });
    try {
      return !Double.isInfinite(new BigDecimal(ascii.toString()).doubleValue());
    }
    catch (NumberFormatException e) {
      return false;
    }
  }

  private static List<TableCell> cells(TableData data) {
    return data.getTableCells() != null ? data.getTableCells() : List.of();
  }

  static String text(TableCell cell) {
    return cell.getText() != null ? cell.getText() : "";
  }

  static int intValue(@Nullable Integer value) {
    return value != null ? value : 0;
  }

  /**
   * Builds the table data of a legacy {@code tabular_chart_data} picture annotation, read as an
   * untyped JSON map.
   */
  static TableData tableDataFromMap(Map<?, ?> map) {
    TableData.Builder builder = TableData.builder()
        .numRows(toInt(map.get("num_rows")))
        .numCols(toInt(map.get("num_cols")));
    if (map.get("table_cells") instanceof List<?> cells) {
      for (Object cellObject : cells) {
        if (cellObject instanceof Map<?, ?> cell) {
          builder.tableCell(TableCell.builder()
              .text(cell.get("text") instanceof String s ? s : "")
              .startRowOffsetIdx(toInt(cell.get("start_row_offset_idx")))
              .endRowOffsetIdx(toInt(cell.get("end_row_offset_idx")))
              .startColOffsetIdx(toInt(cell.get("start_col_offset_idx")))
              .endColOffsetIdx(toInt(cell.get("end_col_offset_idx")))
              .columnHeader(Boolean.TRUE.equals(cell.get("column_header")))
              .rowHeader(Boolean.TRUE.equals(cell.get("row_header")))
              .rowSection(Boolean.TRUE.equals(cell.get("row_section")))
              .build());
        }
      }
    }
    return builder.build();
  }

  private static int toInt(@Nullable Object value) {
    return value instanceof Number n ? n.intValue() : 0;
  }
}
