package ai.docling.core;

import java.util.Locale;

/**
 * String helpers that behave like their Python {@code str} counterparts, where these differ from
 * the plain Java ones.
 */
final class PyStrings {

  private PyStrings() {
  }

  /**
   * Python {@code str.isspace()} for a single code point (e.g. U+00A0 and U+3000 count as
   * whitespace, unlike {@link Character#isWhitespace(int)}).
   */
  static boolean isSpace(int cp) {
    return (cp >= 0x09 && cp <= 0x0D) || (cp >= 0x1C && cp <= 0x20) || cp == 0x85 || cp == 0xA0 || cp == 0x1680 || (cp >= 0x2000 && cp <= 0x200A) || cp == 0x2028 || cp == 0x2029 || cp == 0x202F || cp == 0x205F || cp == 0x3000;
  }

  /**
   * Python {@code str.strip()} without arguments.
   */
  static String strip(String text) {
    return rstrip(lstrip(text));
  }

  /**
   * Python {@code str.lstrip()} without arguments.
   */
  static String lstrip(String text) {
    int start = 0;
    while (start < text.length()) {
      int cp = text.codePointAt(start);
      if (!isSpace(cp)) {
        break;
      }
      start += Character.charCount(cp);
    }
    return text.substring(start);
  }

  /**
   * Python {@code str.rstrip()} without arguments.
   */
  static String rstrip(String text) {
    int end = text.length();
    while (end > 0) {
      int cp = text.codePointBefore(end);
      if (!isSpace(cp)) {
        break;
      }
      end -= Character.charCount(cp);
    }
    return text.substring(0, end);
  }

  /**
   * Whether the first character of the text is whitespace, like Python {@code text[:1].isspace()}.
   */
  static boolean startsWithSpace(String text) {
    return !text.isEmpty() && isSpace(text.codePointAt(0));
  }

  /**
   * Python {@code str.isalnum()} for a single code point: letters plus decimal, digit and numeric
   * characters (e.g. {@code ①} and {@code Ⅳ} count, bullets do not).
   */
  static boolean isAlnum(int cp) {
    if (Character.isLetter(cp)) {
      return true;
    }
    int type = Character.getType(cp);
    return type == Character.DECIMAL_DIGIT_NUMBER || type == Character.LETTER_NUMBER || type == Character.OTHER_NUMBER;
  }

  /**
   * Python {@code str.capitalize()}: the first character in title case, the rest in lower case.
   */
  static String capitalize(String text) {
    if (text.isEmpty()) {
      return text;
    }
    int first = text.codePointAt(0);
    int rest = Character.charCount(first);
    return new String(Character.toChars(Character.toTitleCase(first))) + text.substring(rest).toLowerCase(Locale.ROOT);
  }

  /**
   * Python {@code len()}: the number of code points.
   */
  static int len(String text) {
    return text.codePointCount(0, text.length());
  }

  /**
   * Python {@code html.escape(text, quote=False)}.
   */
  static String escapeHtml(String text) {
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
  }
}
