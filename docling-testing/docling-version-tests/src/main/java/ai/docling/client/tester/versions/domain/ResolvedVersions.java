package ai.docling.client.tester.versions.domain;

import java.util.List;
import java.util.stream.Stream;

/**
 * Everything the generated block holds for one Docling Serve release: the Python versions, then the tracked package versions in tracked-list order.
 */
public record ResolvedVersions(
    ResolvedPython python,
    List<ResolvedPackage> packages) {
  public ResolvedVersions {
    packages = List.copyOf(packages);
  }

  /**
   * The lines of the generated block, in the order they are written.
   */
  public List<GeneratedProperty> properties() {
    return Stream.concat(pythonProperties(), packageProperties())
        .toList();
  }

  private Stream<GeneratedProperty> pythonProperties() {
    return Stream.of(
        new GeneratedProperty(ResolvedPython.MINOR_PROPERTY, this.python.minor()), new GeneratedProperty(ResolvedPython.PATCH_PROPERTY, this.python.patch())
    );
  }

  private Stream<GeneratedProperty> packageProperties() {
    return this.packages.stream()
        .map(pkg -> new GeneratedProperty(pkg.propertyName(), pkg.version()));
  }
}
