package ai.docling.client.tester.model.domain;

/**
 * Exit codes of the {@code model-parity} subcommand.
 */
public final class ModelParityExitCodes {
  /**
   * The Java model matches the schema.
   */
  public static final int OK = 0;

  /**
   * The Java model differs from the schema. The differences were reported (and, when requested, the GitHub issue was opened or updated).
   */
  public static final int DRIFT = 10;

  /**
   * The check could not run: the schema could not be read or the GitHub issue could not be updated.
   */
  public static final int FAILED = 11;

  private ModelParityExitCodes() {
  }
}
