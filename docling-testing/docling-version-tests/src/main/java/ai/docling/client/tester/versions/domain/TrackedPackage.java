package ai.docling.client.tester.versions.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A Python package whose locked version is tracked in the root properties file.
 *
 * @param name the name as written in the tracked list
 * @param normalizedName the lower-case name with normalized separators
 * @param propertyName the derived Gradle property name
 */
public record TrackedPackage(
    String name,
    String normalizedName,
    String propertyName) {
  public TrackedPackage {
    var isConsistent = PackageNames.isValid(normalizedName) && normalizedName.equals(PackageNames.normalize(name)) && propertyName.equals(PackageNames
        .propertyName(normalizedName));

    if (!isConsistent) {
      throw new VersionPropertiesException("Inconsistent tracked package: name '%s', normalized name '%s', property '%s'".formatted(name, normalizedName, propertyName));
    }
  }

  static TrackedPackage of(String name) {
    var stripped = Objects.requireNonNullElse(name, "").strip();
    var normalized = PackageNames.normalize(stripped);

    if (!PackageNames.isValid(normalized)) {
      throw new VersionPropertiesException("'%s' is not a valid Python package name".formatted(stripped));
    }

    return new TrackedPackage(stripped, normalized, PackageNames.propertyName(normalized));
  }

  /**
   * Validates a stream of package names. Fails on invalid names, on names that normalize to the same package, and on distinct names that
   * derive the same property name.
   */
  public static List<TrackedPackage> listOf(Stream<String> names) {
    var packages = names.map(TrackedPackage::of)
        .toList();

    requireNoDuplicates(packages, TrackedPackage::normalizedName, "Package '%s' is tracked more than once (%s)");
    requireNoDuplicates(packages, TrackedPackage::propertyName, "Tracked packages %2$s all derive the same property '%1$s'");

    return packages;
  }

  /**
   * Validates an ordered list of package names. Fails on invalid names, on names that normalize to the same package, and on distinct names that
   * derive the same property name.
   */
  public static List<TrackedPackage> listOf(List<String> names) {
    return listOf(names.stream());
  }

  private static void requireNoDuplicates(List<TrackedPackage> packages, Function<TrackedPackage, String> keyFunction, String messageFormat) {
    packages.stream()
        .collect(Collectors.groupingBy(keyFunction, LinkedHashMap::new, Collectors.mapping(TrackedPackage::name, Collectors.toList())))
        .entrySet()
        .stream()
        .filter(entry -> entry.getValue().size() > 1)
        .findFirst()
        .ifPresent(entry -> {
          throw new VersionPropertiesException(messageFormat.formatted(entry.getKey(), String.join(", ", entry.getValue())));
        });
  }
}
