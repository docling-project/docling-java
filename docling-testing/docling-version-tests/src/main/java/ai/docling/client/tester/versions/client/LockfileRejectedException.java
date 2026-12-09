package ai.docling.client.tester.versions.client;

import org.jspecify.annotations.Nullable;

import ai.docling.client.tester.versions.domain.VersionMetadataException;

/**
 * Thrown when the {@code uv.lock} of a Docling Serve release is deterministically not readable, such as an HTTP 404 for a nonexistent tag.
 * It is never retried.
 */
public final class LockfileRejectedException extends VersionMetadataException {
  public LockfileRejectedException(@Nullable String tag, int statusCode) {
    super((tag != null) ? "Could not read uv.lock for tag %s: HTTP %d".formatted(tag, statusCode) : "HTTP %d".formatted(statusCode));
  }
}
