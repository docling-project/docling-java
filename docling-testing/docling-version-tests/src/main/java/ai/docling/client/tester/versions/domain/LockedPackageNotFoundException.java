package ai.docling.client.tester.versions.domain;

/**
 * Thrown when a tracked package is not locked in the {@code uv.lock} of a Docling Serve release.
 */
public final class LockedPackageNotFoundException extends VersionMetadataException {
  public LockedPackageNotFoundException(String packageName, String tag) {
    super("Package '%s' is not locked in uv.lock for tag %s".formatted(packageName, tag));
  }
}
