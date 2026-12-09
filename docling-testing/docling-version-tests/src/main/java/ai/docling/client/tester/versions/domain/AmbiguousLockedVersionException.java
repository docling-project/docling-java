package ai.docling.client.tester.versions.domain;

import java.util.Collection;
import java.util.List;

/**
 * Thrown when a tracked package is locked at more than one version. The resolver never picks one of them.
 */
public final class AmbiguousLockedVersionException extends VersionMetadataException {
  private final String packageName;
  private final String tag;
  private final List<String> candidates;

  public AmbiguousLockedVersionException(String packageName, String tag, Collection<String> candidates) {
    super("Package '%s' has multiple locked versions in uv.lock for tag %s: %s. The lockfile selects between them with environment markers, so no single version can be chosen."
        .formatted(packageName, tag, String.join(", ", candidates)));
    this.packageName = packageName;
    this.tag = tag;
    this.candidates = List.copyOf(candidates);
  }

  public String packageName() {
    return this.packageName;
  }

  public String tag() {
    return this.tag;
  }

  public List<String> candidates() {
    return this.candidates;
  }
}
