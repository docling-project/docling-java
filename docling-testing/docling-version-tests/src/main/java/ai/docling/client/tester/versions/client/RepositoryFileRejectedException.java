package ai.docling.client.tester.versions.client;

import org.jspecify.annotations.Nullable;

import ai.docling.client.tester.versions.domain.VersionMetadataException;

/**
 * Thrown when a file of an upstream repository at a tag is deterministically not readable, such as an HTTP 404 for a nonexistent tag or a file that
 * moved. It is never retried.
 */
public final class RepositoryFileRejectedException extends VersionMetadataException {
  public RepositoryFileRejectedException(@Nullable String tag, @Nullable String path, int statusCode) {
    super(RepositoryFileMessages.describe(tag, path, "HTTP %d".formatted(statusCode)));
  }
}
