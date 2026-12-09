package ai.docling.client.tester.versions.domain;

/**
 * Base type for every failure that can occur while resolving or maintaining the Docling Serve version metadata.
 */
public abstract class VersionMetadataException extends RuntimeException {
  protected VersionMetadataException(String message) {
    super(message);
  }

  protected VersionMetadataException(String message, Throwable cause) {
    super(message, cause);
  }
}
