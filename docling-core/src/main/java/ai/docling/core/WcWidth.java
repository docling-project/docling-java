package ai.docling.core;

/**
 * Terminal cell width of a string, measured like {@code wcwidth.wcswidth()} from the Python
 * <a href="https://github.com/jquast/wcwidth">wcwidth</a> package, which is what {@code tabulate}
 * uses to pad Markdown table cells.
 * <p>
 * The algorithm follows the pure-Python {@code wcswidth()} of the pinned wcwidth version. The Unicode tables in
 * {@code WcWidthTables} are generated at build time from the {@code wcwidthVersion} Gradle property
 * by {@code generate_wcwidth_tables.py} (in {@code docling-core/src/main/scripts/wcwidth}).
 */
final class WcWidth {

  private static final int ZWJ = 0x200D;
  private static final int VS16 = 0xFE0F;
  private static final int VS15 = 0xFE0E;

  private WcWidth() {
  }

  /**
   * Width of a single code point: -1 for control characters, 0 for zero-width characters, 2 for
   * wide characters and 1 otherwise.
   */
  static int width(int codePoint) {
    if ((codePoint >= 0x20) && (codePoint < 0x7F)) {
      return 1;
    }

    if (inRanges(codePoint, WcWidthTables.CONTROL)) {
      return -1;
    }

    if (inRanges(codePoint, WcWidthTables.ZERO_WIDTH)) {
      return 0;
    }

    return inRanges(codePoint, WcWidthTables.WIDE) ? 2 : 1;
  }

  /**
   * Width of a string, or -1 if it contains a control character.
   */
  static int width(String text) {
    StringWidthScanner scanner = new StringWidthScanner(text.codePoints().toArray());

    while (scanner.hasNext()) {
      scanner.beginCodePoint();

      if (scanner.isZeroWidthJoiner()) {
        scanner.consumeZeroWidthJoiner();
      }
      else if (scanner.isVariationSelectorAfterBase()) {
        scanner.applyVariationSelector();
      }
      else if (scanner.isPairedRegionalIndicator()) {
        scanner.consumePairedRegionalIndicator();
      }
      else if (scanner.isSkinToneModifierAfterEmoji()) {
        scanner.consumeSkinToneModifier();
      }
      else if (!scanner.measureCodePoint()) {
        return -1;
      }
    }

    return scanner.result();
  }

  /**
   * State of one pass over the code points of a string, mirroring the pure-Python
   * {@code wcswidth()} of the pinned wcwidth version. Widths accumulate per grapheme cluster in
   * {@code clusterWidth}; a finished cluster is moved to {@code totalWidth} when the next one
   * starts. Each {@code consume...} or {@code measure...} method handles one kind of code point and
   * advances past what it consumed.
   */
  private static final class StringWidthScanner {

    private static final int NO_BASE = -2;

    private final int[] codePoints;
    @lombok.experimental.NonFinal
    private int idx = 0;
    @lombok.experimental.NonFinal
    private int totalWidth = 0;
    @lombok.experimental.NonFinal
    private int clusterWidth = 0;
    @lombok.experimental.NonFinal
    private int lastMeasuredIdx = NO_BASE;
    @lombok.experimental.NonFinal
    private int lastMeasuredUcs = -1;
    @lombok.experimental.NonFinal
    private int lastMeasuredWidth = 0;
    @lombok.experimental.NonFinal
    private boolean prevWasVirama = false;
    @lombok.experimental.NonFinal
    private boolean regionalIndicatorUnpaired = false;
    @lombok.experimental.NonFinal
    private boolean regionalIndicatorUnpairedBefore = false;

    StringWidthScanner(int[] codePoints) {
      this.codePoints = codePoints;
    }

    boolean hasNext() {
      return idx < codePoints.length;
    }

    /**
     * Starts a code point. A regional indicator only pairs with the one immediately before it, so
     * any other code point in between ends the pair.
     */
    void beginCodePoint() {
      regionalIndicatorUnpairedBefore = regionalIndicatorUnpaired;
      regionalIndicatorUnpaired = false;
    }

    int result() {
      return totalWidth + clusterWidth;
    }

    private int current() {
      return codePoints[idx];
    }

    boolean isZeroWidthJoiner() {
      return current() == ZWJ;
    }

    /**
     * A ZWJ joins the next code point to the current cluster without adding width, except right
     * after a virama, where it is just skipped.
     */
    void consumeZeroWidthJoiner() {
      if (prevWasVirama) {
        idx += 1;
      }
      else if (idx + 1 < codePoints.length) {
        lastMeasuredWidth = 0;
        prevWasVirama = false;
        idx += 2;
      }
      else {
        prevWasVirama = false;
        idx += 1;
      }
    }

    boolean isVariationSelectorAfterBase() {
      int ucs = current();
      return ((ucs == VS16) || (ucs == VS15)) && (lastMeasuredIdx >= 0);
    }

    /**
     * VS16 (emoji presentation) widens a narrow base to 2 cells; VS15 (text presentation) narrows a
     * wide base to 1 cell. Either selector ends the base, so a second selector has no effect.
     */
    void applyVariationSelector() {
      if (current() == VS16) {
        if (inRanges(lastMeasuredUcs, WcWidthTables.VS16_NARROW_TO_WIDE)) {
          clusterWidth = 2;
        }
      }
      else if (inRanges(lastMeasuredUcs, WcWidthTables.VS15_WIDE_TO_NARROW) && (lastMeasuredWidth == 2)) {
        totalWidth -= 1;
      }

      lastMeasuredIdx = NO_BASE;
      idx += 1;
    }

    /**
     * The second regional indicator of a flag pair; the first one is measured like any other
     * character.
     */
    boolean isPairedRegionalIndicator() {
      return regionalIndicatorUnpairedBefore && isRegionalIndicator(current());
    }

    void consumePairedRegionalIndicator() {
      lastMeasuredUcs = current();
      idx += 1;
    }

    boolean isSkinToneModifierAfterEmoji() {
      int ucs = current();
      return (ucs >= WcWidthTables.FITZPATRICK_FIRST) && (ucs <= WcWidthTables.FITZPATRICK_LAST) && inRanges(lastMeasuredUcs, WcWidthTables.EMOJI_ZWJ);
    }

    void consumeSkinToneModifier() {
      idx += 1;
    }

    /**
     * Measures any other code point. Returns false for control characters, which make the whole
     * string unmeasurable.
     */
    boolean measureCodePoint() {
      int ucs = current();
      regionalIndicatorUnpaired = isRegionalIndicator(ucs) && !regionalIndicatorUnpairedBefore;
      int w = width(ucs);

      if (w < 0) {
        return false;
      }

      if (w > 0) {
        startOrExtendCluster(ucs, w);
      }
      else {
        applyZeroWidthMark(ucs);
      }

      idx += 1;
      return true;
    }

    private void startOrExtendCluster(int ucs, int w) {
      if (prevWasVirama) {
        // A consonant after a virama forms a conjunct with the previous one, capped at 2 cells.
        clusterWidth = 2;
      }
      else {
        totalWidth += clusterWidth;
        clusterWidth = w;
      }

      lastMeasuredIdx = idx;
      lastMeasuredUcs = ucs;
      lastMeasuredWidth = w;
      prevWasVirama = false;
    }

    private void applyZeroWidthMark(int ucs) {
      if (inRanges(ucs, WcWidthTables.VIRAMA)) {
        prevWasVirama = true;
      }
      else if ((lastMeasuredIdx >= 0) && inRanges(ucs, WcWidthTables.SPACING_MARK)) {
        clusterWidth = 2;
        lastMeasuredIdx = NO_BASE;
        prevWasVirama = false;
      }
      else {
        prevWasVirama = false;
      }
    }

    private static boolean isRegionalIndicator(int ucs) {
      return (ucs >= WcWidthTables.REGIONAL_INDICATOR_FIRST) && (ucs <= WcWidthTables.REGIONAL_INDICATOR_LAST);
    }
  }

  private static boolean inRanges(int codePoint, int[] ranges) {
    int lo = 0;
    int hi = ranges.length / 2 - 1;

    if ((hi < 0) || (codePoint < ranges[0]) || (codePoint > ranges[ranges.length - 1])) {
      return false;
    }

    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;

      if (codePoint < ranges[2 * mid]) {
        hi = mid - 1;
      }
      else if (codePoint > ranges[2 * mid + 1]) {
        lo = mid + 1;
      }
      else {
        return true;
      }
    }

    return false;
  }
}
