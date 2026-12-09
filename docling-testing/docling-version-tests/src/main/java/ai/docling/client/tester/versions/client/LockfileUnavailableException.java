package ai.docling.client.tester.versions.client;

import org.jspecify.annotations.Nullable;

import ai.docling.client.tester.versions.domain.VersionMetadataException;

/**
 * Thrown for transient failures while reading the {@code uv.lock} of a Docling Serve release (I/O errors, timeouts, HTTP 408, 429 and 5xx).
 * This is the only exception the lockfile fetch retries.
 */
public final class LockfileUnavailableException extends VersionMetadataException {
  public LockfileUnavailableException(@Nullable String tag, String reason, @Nullable Throwable cause) {
    super((tag != null) ? "Could not read uv.lock for tag %s: %s".formatted(tag, reason) : reason, cause);
  }
}
