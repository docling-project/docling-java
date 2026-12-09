package ai.docling.client.tester.versions.service;

import java.nio.file.Path;

import ai.docling.client.tester.versions.domain.VersionMetadataException;

/**
 * Thrown when the machine-readable metadata outputs cannot be written to the {@code --metadata-output} file.
 */
public final class MetadataOutputException extends VersionMetadataException {
  public MetadataOutputException(Path path, Throwable cause) {
    super("Could not write metadata output to %s: %s".formatted(path, cause.getMessage()), cause);
  }
}
