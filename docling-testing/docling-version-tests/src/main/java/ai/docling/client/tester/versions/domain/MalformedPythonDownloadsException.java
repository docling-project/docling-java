package ai.docling.client.tester.versions.domain;

/**
 * Thrown when the Python download metadata of a uv release ({@code download-metadata.json}) does not have the expected content.
 */
public final class MalformedPythonDownloadsException extends VersionMetadataException {
  public MalformedPythonDownloadsException(String message) {
    super(message);
  }
}
