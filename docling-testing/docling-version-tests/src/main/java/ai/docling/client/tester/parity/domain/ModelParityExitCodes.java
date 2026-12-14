package ai.docling.client.tester.parity.domain;

/**
 * Exit codes of the {@code model-parity} subcommand.
 */
public final class ModelParityExitCodes {
  /**
   * The check ran. There are no drift findings, or the command ran with {@code --report-only}; notes may remain.
   */
  public static final int OK = 0;

  /**
   * The strict check found drift. The report was written (and, when requested, the GitHub issue was opened or updated).
   */
  public static final int DRIFT = 10;

  /**
   * The check itself failed: the schema could not be read, or the GitHub issue could not be looked up or updated.
   */
  public static final int FAILED = 11;

  private ModelParityExitCodes() {
  }
}
