package ai.docling.client.tester.versions.domain;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.tomlj.Toml;
import org.tomlj.TomlInvalidTypeException;
import org.tomlj.TomlTable;

/**
 * The locked package versions of one Docling Serve release, read from its {@code uv.lock}.
 */
public record LockedPackages(
    String tag,
    Map<String, SortedSet<String>> versionsByNormalizedName) {
  public LockedPackages {
    versionsByNormalizedName = versionsByNormalizedName.entrySet()
        .stream()
        .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> Collections.unmodifiableSortedSet(new TreeSet<>(entry.getValue()))));
  }

  public static LockedPackages parse(String tag, String lockfile) {
    var result = Toml.parse(lockfile);

    if (result.hasErrors()) {
      throw new MalformedLockfileException(tag, result.errors().getFirst().toString());
    }

    try {
      var packages = Optional.ofNullable(result.getArray("package"))
          .orElseThrow(() -> new MalformedLockfileException(tag, "there is no [[package]] table"));

      Map<String, SortedSet<String>> versions = IntStream.range(0, packages.size())
          .mapToObj(packages::getTable)
          .map(table -> toNameAndVersion(tag, table))
          .flatMap(Optional::stream)
          .collect(Collectors.groupingBy(
              NameAndVersion::normalizedName, Collectors.mapping(NameAndVersion::version, Collectors.<String, SortedSet<String>>toCollection(TreeSet::new))
          ));

      return new LockedPackages(tag, versions);
    }
    catch (TomlInvalidTypeException e) {
      throw new MalformedLockfileException(tag, "package is not an array of tables, or a [[package]] entry's name or version is not a string");
    }
  }

  /**
   * Resolves each tracked package to its single locked version, in the order given.
   *
   * @throws LockedPackageNotFoundException if a package is not locked
   * @throws AmbiguousLockedVersionException if a package is locked at more than one version
   */
  public List<ResolvedPackage> resolve(List<TrackedPackage> trackedPackages) {
    return trackedPackages.stream()
        .map(this::resolve)
        .toList();
  }

  private ResolvedPackage resolve(TrackedPackage trackedPackage) {
    var versions = Optional.ofNullable(this.versionsByNormalizedName.get(trackedPackage.normalizedName()))
        .orElseThrow(() -> new LockedPackageNotFoundException(trackedPackage.name(), this.tag));

    return Optional.of(versions)
        .filter(candidates -> candidates.size() == 1)
        .map(SortedSet::first)
        .map(version -> new ResolvedPackage(trackedPackage, version))
        .orElseThrow(() -> new AmbiguousLockedVersionException(trackedPackage.name(), this.tag, versions));
  }

  private static Optional<NameAndVersion> toNameAndVersion(String tag, TomlTable table) {
    var name = Optional.ofNullable(table.getString("name"))
        .orElseThrow(() -> new MalformedLockfileException(tag, "a [[package]] table has no name"));

    // Virtual and dynamic packages have no version and cannot be tracked.
    return Optional.ofNullable(table.getString("version"))
        .map(version -> new NameAndVersion(PackageNames.normalize(name), version));
  }

  private record NameAndVersion(
      String normalizedName,
      String version) {
  }
}
