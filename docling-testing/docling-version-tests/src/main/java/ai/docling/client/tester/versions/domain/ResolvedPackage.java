package ai.docling.client.tester.versions.domain;

/**
 * A tracked package together with the version locked by a Docling Serve release.
 */
public record ResolvedPackage(
    TrackedPackage trackedPackage,
    String version) {
  public String name() {
    return this.trackedPackage.name();
  }

  public String propertyName() {
    return this.trackedPackage.propertyName();
  }
}
