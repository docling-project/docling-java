package ai.docling.client.tester.parity.command;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;

import org.kohsuke.github.GHException;

import ai.docling.client.tester.parity.domain.ModelParityExitCodes;
import ai.docling.client.tester.parity.domain.ModelParityReport;
import ai.docling.client.tester.parity.service.ModelParityChecker;
import ai.docling.client.tester.parity.service.ModelParityIssueReporter;
import ai.docling.core.DoclingDocument;

import io.quarkus.logging.Log;

/**
 * Compares the Java model in docling-core ({@link DoclingDocument} and the types it reaches) with the JSON Schema of docling-core's
 * {@code DoclingDocument}.
 * <p>
 * By default this is a strict check that fails with {@link ModelParityExitCodes#DRIFT} when there are drift findings; notes alone never fail it. With
 * {@code --report-only} it succeeds with findings, so only an operational error (an unreadable schema, a failed GitHub update) fails it. Exit codes are
 * defined in {@link ModelParityExitCodes}.
 */
@Command(name = "model-parity", mixinStandardHelpOptions = true, description = {
    "Compare the Java DoclingDocument model with the JSON Schema of docling-core's DoclingDocument.",
    "Exits with 10 when there are drift findings (notes alone don't fail the check), or 0 with --report-only.",
    "Exits with 11 when the check itself fails: the schema can't be read, or the GitHub issue can't be looked up or updated."
})
public class ModelParityCommand implements Callable<Integer> {
  @Option(names = {
      "-s",
      "--schema"
  }, required = true, description = "The JSON Schema of DoclingDocument (written by :docling-version-tests:generateDoclingDocumentSchema).")
  Path schema;

  @Option(names = {
      "--docling-core-version"
  }, required = true, description = "The docling-core version the schema was generated from.")
  String doclingCoreVersion;

  @Option(names = {
      "-o",
      "--report-output"
  }, description = "Write the Markdown report to this file. Parent directories are created.")
  Path reportOutput;

  @Option(names = {
      "--report-only"
  }, description = "Succeed even when there are drift findings, as the weekly report does. Operational errors still exit with 11.", negatable = true, defaultValue = "false")
  boolean reportOnly;

  @Option(names = {
      "-g",
      "--create-github-issue"
  }, description = {
      "Keep a GitHub issue in step with the report: open or update its description while drift findings or notes remain,",
      "and comment and close it once the report is empty. Needs GITHUB_TOKEN."
  }, negatable = true, defaultValue = "false")
  boolean createGithubIssue;

  private final ModelParityChecker checker;
  private final ModelParityIssueReporter issueReporter;

  ModelParityCommand(ModelParityChecker checker, ModelParityIssueReporter issueReporter) {
    this.checker = checker;
    this.issueReporter = issueReporter;
  }

  @Override
  public Integer call() {
    ModelParityReport report;

    try {
      report = this.checker.check(this.schema, DoclingDocument.class, this.doclingCoreVersion);
      writeReport(report);
    }
    catch (IOException | JacksonException | IllegalArgumentException e) {
      Log.errorf("Model parity check failed: %s", e.getMessage());
      return ModelParityExitCodes.FAILED;
    }

    if (report.hasDrift()) {
      Log.warnf("%s%n%n%s", report.summary(), report.toMarkdown());
    }
    else {
      Log.info(report.summary());
    }

    if (this.createGithubIssue) {
      try {
        this.issueReporter.report(report);
      }
      // The GitHub client wraps I/O failures while paging in the unchecked GHException.
      catch (IOException | GHException e) {
        Log.errorf(e, "Could not update the model parity GitHub issue: %s", e.getMessage());
        return ModelParityExitCodes.FAILED;
      }
    }

    return (report.hasDrift() && !this.reportOnly) ? ModelParityExitCodes.DRIFT : ModelParityExitCodes.OK;
  }

  private void writeReport(ModelParityReport report) throws IOException {
    if (this.reportOutput == null) {
      return;
    }

    var parent = this.reportOutput.toAbsolutePath().getParent();

    if (parent != null) {
      Files.createDirectories(parent);
    }

    Files.writeString(this.reportOutput, report.toMarkdown(), StandardCharsets.UTF_8);
  }
}
