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
    return switch (cp) {
      case 0x09, 0x0A, 0x0B, 0x0C, 0x0D, // CHARACTER TABULATION .. CARRIAGE RETURN
          0x1C, 0x1D, 0x1E, 0x1F, // INFORMATION SEPARATOR FOUR .. ONE
          0x20, // SPACE
          0x85, // NEXT LINE
          0xA0, // NO-BREAK SPACE
          0x1680, // OGHAM SPACE MARK
          0x2000, 0x2001, 0x2002, 0x2003, 0x2004, 0x2005, 0x2006, 0x2007, 0x2008, 0x2009, 0x200A, // EN QUAD .. HAIR SPACE
          0x2028, // LINE SEPARATOR
          0x2029, // PARAGRAPH SEPARATOR
          0x202F, // NARROW NO-BREAK SPACE
          0x205F, // MEDIUM MATHEMATICAL SPACE
          0x3000 -> // IDEOGRAPHIC SPACE
          true;
      default ->
          false;
    };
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

    // every whitespace code point is a single char, and a surrogate is never whitespace
    while ((start < text.length()) && isSpace(text.charAt(start))) {
      start++;
    }

    return text.substring(start);
  }

  /**
   * Python {@code str.rstrip()} without arguments.
   */
  static String rstrip(String text) {
    int end = text.length();

    // every whitespace code point is a single char, and a surrogate is never whitespace
    while ((end > 0) && isSpace(text.charAt(end - 1))) {
      end--;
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
    return (type == Character.DECIMAL_DIGIT_NUMBER) || (type == Character.LETTER_NUMBER) || (type == Character.OTHER_NUMBER);
  }

  /**
   * Python {@code str.capitalize()}: the first character in title case, the rest in lower case.
   * <p>
   * The first character uses the full Unicode titlecase mapping, which can expand to several code
   * points (e.g. {@code ß} becomes {@code Ss} and {@code ﬁ} becomes {@code Fi}). The rest is
   * lowercased in the context of the whole string, so the first character still counts as preceding
   * context for the Greek final-sigma rule (e.g. {@code ΟΣ} becomes {@code Ος}, not {@code Οσ}).
   */
  static String capitalize(String text) {
    if (text.isEmpty()) {
      return text;
    }

    int first = text.codePointAt(0);
    String lowered = text.toLowerCase(Locale.ROOT);
    String firstLowered = new String(Character.toChars(first)).toLowerCase(Locale.ROOT);
    // Lowercasing never drops or reorders the leading character, so the lowercased string starts
    // with the lowercased first character; fall back to the suffix alone if that ever changes.
    String rest = lowered.startsWith(firstLowered) ? lowered.substring(firstLowered.length()) : text.substring(Character.charCount(first)).toLowerCase(Locale.ROOT);
    return titleCase(first) + rest;
  }

  /**
   * The full Unicode titlecase mapping of a single code point, like the first character of Python
   * {@code str.capitalize()}. {@link Character#toTitleCase(int)} only returns one code point, so the
   * unconditional multi-code-point titlecase mappings of Unicode 15.1 {@code SpecialCasing.txt} are
   * listed here (e.g. {@code ß} to {@code Ss}, {@code ŉ} to {@code ʼN}, {@code ﬁ} to {@code Fi}).
   */
  private static String titleCase(int cp) {
    return switch (cp) {
      case 0x00DF ->
          "Ss"; // LATIN SMALL LETTER SHARP S
      case 0x0149 ->
          "\u02BCN"; // LATIN SMALL LETTER N PRECEDED BY APOSTROPHE
      case 0x01F0 ->
          "J\u030C"; // LATIN SMALL LETTER J WITH CARON
      case 0x0390 ->
          "\u0399\u0308\u0301"; // GREEK SMALL LETTER IOTA WITH DIALYTIKA AND TONOS
      case 0x03B0 ->
          "\u03A5\u0308\u0301"; // GREEK SMALL LETTER UPSILON WITH DIALYTIKA AND TONOS
      case 0x0587 ->
          "\u0535\u0582"; // ARMENIAN SMALL LIGATURE ECH YIWN
      case 0x1E96 ->
          "H\u0331"; // LATIN SMALL LETTER H WITH LINE BELOW
      case 0x1E97 ->
          "T\u0308"; // LATIN SMALL LETTER T WITH DIAERESIS
      case 0x1E98 ->
          "W\u030A"; // LATIN SMALL LETTER W WITH RING ABOVE
      case 0x1E99 ->
          "Y\u030A"; // LATIN SMALL LETTER Y WITH RING ABOVE
      case 0x1E9A ->
          "A\u02BE"; // LATIN SMALL LETTER A WITH RIGHT HALF RING
      case 0x1F50 ->
          "\u03A5\u0313"; // GREEK SMALL LETTER UPSILON WITH PSILI
      case 0x1F52 ->
          "\u03A5\u0313\u0300"; // GREEK SMALL LETTER UPSILON WITH PSILI AND VARIA
      case 0x1F54 ->
          "\u03A5\u0313\u0301"; // GREEK SMALL LETTER UPSILON WITH PSILI AND OXIA
      case 0x1F56 ->
          "\u03A5\u0313\u0342"; // GREEK SMALL LETTER UPSILON WITH PSILI AND PERISPOMENI
      case 0x1FB2 ->
          "\u1FBA\u0345"; // GREEK SMALL LETTER ALPHA WITH VARIA AND YPOGEGRAMMENI
      case 0x1FB4 ->
          "\u0386\u0345"; // GREEK SMALL LETTER ALPHA WITH OXIA AND YPOGEGRAMMENI
      case 0x1FB6 ->
          "\u0391\u0342"; // GREEK SMALL LETTER ALPHA WITH PERISPOMENI
      case 0x1FB7 ->
          "\u0391\u0342\u0345"; // GREEK SMALL LETTER ALPHA WITH PERISPOMENI AND YPOGEGRAMMENI
      case 0x1FC2 ->
          "\u1FCA\u0345"; // GREEK SMALL LETTER ETA WITH VARIA AND YPOGEGRAMMENI
      case 0x1FC4 ->
          "\u0389\u0345"; // GREEK SMALL LETTER ETA WITH OXIA AND YPOGEGRAMMENI
      case 0x1FC6 ->
          "\u0397\u0342"; // GREEK SMALL LETTER ETA WITH PERISPOMENI
      case 0x1FC7 ->
          "\u0397\u0342\u0345"; // GREEK SMALL LETTER ETA WITH PERISPOMENI AND YPOGEGRAMMENI
      case 0x1FD2 ->
          "\u0399\u0308\u0300"; // GREEK SMALL LETTER IOTA WITH DIALYTIKA AND VARIA
      case 0x1FD3 ->
          "\u0399\u0308\u0301"; // GREEK SMALL LETTER IOTA WITH DIALYTIKA AND OXIA
      case 0x1FD6 ->
          "\u0399\u0342"; // GREEK SMALL LETTER IOTA WITH PERISPOMENI
      case 0x1FD7 ->
          "\u0399\u0308\u0342"; // GREEK SMALL LETTER IOTA WITH DIALYTIKA AND PERISPOMENI
      case 0x1FE2 ->
          "\u03A5\u0308\u0300"; // GREEK SMALL LETTER UPSILON WITH DIALYTIKA AND VARIA
      case 0x1FE3 ->
          "\u03A5\u0308\u0301"; // GREEK SMALL LETTER UPSILON WITH DIALYTIKA AND OXIA
      case 0x1FE4 ->
          "\u03A1\u0313"; // GREEK SMALL LETTER RHO WITH PSILI
      case 0x1FE6 ->
          "\u03A5\u0342"; // GREEK SMALL LETTER UPSILON WITH PERISPOMENI
      case 0x1FE7 ->
          "\u03A5\u0308\u0342"; // GREEK SMALL LETTER UPSILON WITH DIALYTIKA AND PERISPOMENI
      case 0x1FF2 ->
          "\u1FFA\u0345"; // GREEK SMALL LETTER OMEGA WITH VARIA AND YPOGEGRAMMENI
      case 0x1FF4 ->
          "\u038F\u0345"; // GREEK SMALL LETTER OMEGA WITH OXIA AND YPOGEGRAMMENI
      case 0x1FF6 ->
          "\u03A9\u0342"; // GREEK SMALL LETTER OMEGA WITH PERISPOMENI
      case 0x1FF7 ->
          "\u03A9\u0342\u0345"; // GREEK SMALL LETTER OMEGA WITH PERISPOMENI AND YPOGEGRAMMENI
      case 0xFB00 ->
          "Ff"; // LATIN SMALL LIGATURE FF
      case 0xFB01 ->
          "Fi"; // LATIN SMALL LIGATURE FI
      case 0xFB02 ->
          "Fl"; // LATIN SMALL LIGATURE FL
      case 0xFB03 ->
          "Ffi"; // LATIN SMALL LIGATURE FFI
      case 0xFB04 ->
          "Ffl"; // LATIN SMALL LIGATURE FFL
      case 0xFB05, 0xFB06 ->
          "St"; // LATIN SMALL LIGATURE LONG S T, LATIN SMALL LIGATURE ST
      case 0xFB13 ->
          "\u0544\u0576"; // ARMENIAN SMALL LIGATURE MEN NOW
      case 0xFB14 ->
          "\u0544\u0565"; // ARMENIAN SMALL LIGATURE MEN ECH
      case 0xFB15 ->
          "\u0544\u056B"; // ARMENIAN SMALL LIGATURE MEN INI
      case 0xFB16 ->
          "\u054E\u0576"; // ARMENIAN SMALL LIGATURE VEW NOW
      case 0xFB17 ->
          "\u0544\u056D"; // ARMENIAN SMALL LIGATURE MEN XEH
      default ->
          new String(Character.toChars(Character.toTitleCase(cp)));
    };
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
