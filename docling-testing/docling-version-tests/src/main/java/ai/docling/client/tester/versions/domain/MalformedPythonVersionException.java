package ai.docling.client.tester.versions.domain;

/**
 * Thrown when the {@code .python-version} of a Docling Serve release, or the Python download metadata of a uv release, does not have the expected
 * content.
 */
public final class MalformedPythonVersionException extends VersionMetadataException {
  public MalformedPythonVersionException(String message) {
    super(message);
  }
}
