package ai.docling.client.tester.versions.domain;

/**
 * Thrown when the {@code uv.lock} of a Docling Serve release cannot be parsed or does not have the expected structure.
 */
public final class MalformedLockfileException extends VersionMetadataException {
  private final String tag;
  private final String reason;

  public MalformedLockfileException(String tag, String reason) {
    super("Malformed uv.lock for tag %s: %s".formatted(tag, reason));
    this.tag = tag;
    this.reason = reason;
  }

  public String tag() {
    return this.tag;
  }

  public String reason() {
    return this.reason;
  }
}
