package ai.docling.client.tester.versions.domain;

/**
 * Thrown when no stable patch release of a Python minor version can be downloaded by uv on every supported platform.
 */
public final class PythonVersionNotDownloadableException extends VersionMetadataException {
  public PythonVersionNotDownloadableException(String message) {
    super(message);
  }
}
