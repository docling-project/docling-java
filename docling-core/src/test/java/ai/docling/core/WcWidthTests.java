package ai.docling.core;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Parity tests for {@link WcWidth#width(String)}. The expected widths were produced by
 * {@code wcwidth.wcswidth()} from Python wcwidth 0.9.5.
 */
class WcWidthTests {

  @ParameterizedTest(name = "{0}")
  @CsvSource({
      "plain ASCII, 'abc', 3",
      "empty string, '', 0",
      "ZWJ family emoji, '\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66', 2",
      "ZWJ woman technologist, '\uD83D\uDC69\u200D\uD83D\uDCBB', 2",
      "trailing ZWJ, 'a\u200D', 1",
      "ZWJ alone, '\u200D', 0",
      "VS16 emoji presentation, '\u2764\uFE0F', 2",
      "VS15 text presentation, '\u2764\uFE0E', 1",
      "VS16 after copyright sign, '\u00A9\uFE0F', 2",
      "VS15 after watch, '\u231A\uFE0E', 1",
      "VS16 alone, '\uFE0F', 0",
      "flag pair, '\uD83C\uDDE9\uD83C\uDDEA', 2",
      "odd regional indicator, '\uD83C\uDDE9', 2",
      "three regional indicators, '\uD83C\uDDE9\uD83C\uDDEA\uD83C\uDDEB', 4",
      "two flag pairs, '\uD83C\uDDE9\uD83C\uDDEA\uD83C\uDDEB\uD83C\uDDF7', 4",
      "Fitzpatrick skin tone, '\uD83D\uDC4D\uD83C\uDFFD', 2",
      "Fitzpatrick before ZWJ, '\uD83D\uDC69\uD83C\uDFFD\u200D\uD83D\uDCBB', 2",
      "Devanagari conjunct with virama, '\u0915\u094D\u0937', 2",
      "Devanagari spacing vowel sign, '\u0915\u093E', 2",
      "Devanagari virama ZWJ conjunct, '\u0915\u094D\u200D\u0937', 2",
      "keycap sequence, '1\uFE0F\u20E3', 2",
      "rainbow flag, '\uD83C\uDFF3\uFE0F\u200D\uD83C\uDF08', 2",
      "line feed is a control, 'a\nb', -1",
      "tab is a control, 'a\tb', -1",
      "C1 control, 'a\u0085b', -1",
      "NUL, '\u0000', 0"
  })
  void stringWidthMatchesPythonWcwidth(String description, String text, int expected) {
    assertThat(WcWidth.width(text)).isEqualTo(expected);
  }
}
