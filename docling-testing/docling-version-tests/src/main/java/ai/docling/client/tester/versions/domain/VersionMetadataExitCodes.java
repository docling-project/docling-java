package ai.docling.client.tester.versions.domain;

/**
 * Process exit codes of the Docling Serve version metadata commands: {@code serve-versions} and the version tester with
 * {@code --update-default-image}.
 * <p>
 * They are {@code int} constants rather than an enum because picocli commands return an {@code Integer} and Quarkus'
 * {@code @Launch(exitCode = ...)} needs a compile-time constant. Every failure code is 10 or higher, so none overlaps picocli's own codes:
 * {@code 1} for an unexpected exception and {@code 2} for a usage error.
 */
public final class VersionMetadataExitCodes {
  /** The operation succeeded. */
  public static final int OK = 0;

  /** {@code serve-versions verify} only: the generated versions differ from the tag's {@code uv.lock}. */
  public static final int DRIFT = 10;

  /** The properties file is invalid, or the lockfile lookup failed deterministically (missing or ambiguous package, malformed lockfile, HTTP 404). */
  public static final int FAILED = 11;

  /** The lockfile stayed unavailable after the retries (I/O errors, timeouts, HTTP 408, 429 and 5xx). */
  public static final int UNAVAILABLE = 12;

  private VersionMetadataExitCodes() {
  }
}
