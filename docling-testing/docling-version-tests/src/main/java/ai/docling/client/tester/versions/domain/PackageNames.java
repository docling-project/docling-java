package ai.docling.client.tester.versions.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

final class PackageNames {
  private static final Pattern SEPARATORS = Pattern.compile("[-_.]+");
  private static final Pattern NORMALIZED = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

  private PackageNames() {
  }

  /**
   * Normalizes a Python package name: lower case, with each run of hyphens, underscores and periods collapsed to one hyphen.
   */
  static String normalize(String name) {
    return SEPARATORS.matcher(name.strip().toLowerCase(Locale.ROOT)).replaceAll("-");
  }

  static boolean isValid(String normalizedName) {
    return NORMALIZED.matcher(normalizedName).matches();
  }

  /**
   * Converts a normalized package name to its Gradle property name: lower camel case followed by {@code Version}.
   */
  static String propertyName(String normalizedName) {
    var words = Arrays.stream(normalizedName.split("-"))
        .filter(word -> !word.isEmpty())
        .toList();
    var camelCase = words.stream()
        .skip(1)
        .map(word -> word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1))
        .collect(Collectors.joining());

    return words.getFirst() + camelCase + "Version";
  }
}
