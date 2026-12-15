package ai.docling.client.tester.parity.command;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.Callable;

import org.kohsuke.github.GHException;

import ai.docling.client.tester.parity.domain.ModelParityExitCodes;
import ai.docling.client.tester.parity.domain.ModelParityReport;
import ai.docling.client.tester.parity.service.ModelParityIssueReporter;
import ai.docling.client.tester.parity.service.ModelParityResults;

import io.quarkus.logging.Log;

/**
 * Publishes a saved model parity result to the GitHub tracker issue, without generating the schema or comparing the model again.
 * <p>
 * The result is validated before the first GitHub call, so a missing or malformed result never touches the issue. Any failure exits with
 * {@link ModelParityExitCodes#FAILED}.
 */
@Command(name = "model-parity-publish", mixinStandardHelpOptions = true, description = {
    "Keep the model parity GitHub issue in step with a result saved by model-parity --result-output: open or update its description while",
    "drift findings or notes remain, and comment and close it once the result is empty. Needs GITHUB_TOKEN.",
    "Exits with 11 when the result is missing or malformed, or the issue can't be looked up or updated."
})
public class ModelParityPublishCommand implements Callable<Integer> {
  @Option(names = {
      "--result"
  }, required = true, description = "The JSON result written by model-parity --result-output.")
  Path result;

  private final ModelParityResults results;
  private final ModelParityIssueReporter issueReporter;

  ModelParityPublishCommand(ModelParityResults results, ModelParityIssueReporter issueReporter) {
    this.results = results;
    this.issueReporter = issueReporter;
  }

  @Override
  public Integer call() {
    ModelParityReport report;

    try {
      report = this.results.read(this.result);
    }
    catch (IOException | IllegalArgumentException e) {
      Log.errorf("Could not read the model parity result: %s", e.getMessage());
      return ModelParityExitCodes.FAILED;
    }

    try {
      this.issueReporter.report(report);
    }
    // The GitHub client wraps I/O failures while paging in the unchecked GHException.
    catch (IOException | GHException e) {
      Log.errorf(e, "Could not update the model parity GitHub issue: %s", e.getMessage());
      return ModelParityExitCodes.FAILED;
    }

    return ModelParityExitCodes.OK;
  }
}
