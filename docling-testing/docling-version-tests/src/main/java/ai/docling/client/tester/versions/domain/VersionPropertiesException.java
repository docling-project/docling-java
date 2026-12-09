package ai.docling.client.tester.versions.domain;

/**
 * Thrown when the root properties file cannot be read or written, or does not have the expected structure.
 */
public final class VersionPropertiesException extends VersionMetadataException {
  public VersionPropertiesException(String message) {
    super(message);
  }

  public VersionPropertiesException(String message, Throwable cause) {
    super(message, cause);
  }
}
