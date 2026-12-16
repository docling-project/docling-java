package ai.docling.client.tester.parity.domain;

/**
 * Exit codes for {@code model-parity} and {@code model-parity-publish}.
 */
public final class ModelParityExitCodes {
  /**
   * The check passed, ran with {@code --report-only}, or publication succeeded.
   */
  public static final int OK = 0;

  /**
   * The strict check found drift. Publishing is a separate command.
   */
  public static final int DRIFT = 10;

  /**
   * The check or publication failed, including invalid input, output errors and GitHub failures.
   */
  public static final int FAILED = 11;

  private ModelParityExitCodes() {
  }
}
