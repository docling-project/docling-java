package ai.docling.client.tester.versions.client;

import org.jspecify.annotations.Nullable;

import ai.docling.client.tester.versions.domain.VersionMetadataException;

/**
 * Thrown for transient failures while reading a file of an upstream repository at a tag (I/O errors, timeouts, HTTP 408, 429 and 5xx).
 * This is the only exception the repository file fetches retry.
 */
public final class RepositoryFileUnavailableException extends VersionMetadataException {
  public RepositoryFileUnavailableException(@Nullable String tag, @Nullable String path, String reason, @Nullable Throwable cause) {
    super(RepositoryFileMessages.describe(tag, path, reason), cause);
  }
}
