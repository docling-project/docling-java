package ai.docling.client.tester.versions.domain;

import java.util.Collection;

/**
 * Thrown when a tracked package is locked at more than one version. The resolver never picks one of them.
 */
public final class AmbiguousLockedVersionException extends VersionMetadataException {
  AmbiguousLockedVersionException(String packageName, String tag, Collection<String> candidates) {
    super("Package '%s' has multiple locked versions in uv.lock for tag %s: %s. The lockfile selects between them with environment markers, so no single version can be chosen."
        .formatted(packageName, tag, String.join(", ", candidates)));
  }
}
