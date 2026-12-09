package ai.docling.client.tester.versions.domain;

/**
 * Thrown when a tracked package is not locked in the {@code uv.lock} of a Docling Serve release.
 */
public final class LockedPackageNotFoundException extends VersionMetadataException {
  private final String packageName;
  private final String tag;

  public LockedPackageNotFoundException(String packageName, String tag) {
    super("Package '%s' is not locked in uv.lock for tag %s".formatted(packageName, tag));
    this.packageName = packageName;
    this.tag = tag;
  }

  public String packageName() {
    return this.packageName;
  }

  public String tag() {
    return this.tag;
  }
}
