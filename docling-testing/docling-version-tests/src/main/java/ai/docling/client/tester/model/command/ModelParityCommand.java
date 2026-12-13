package ai.docling.client.tester.model.command;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;

import ai.docling.client.tester.model.domain.ModelParityExitCodes;
import ai.docling.client.tester.model.service.ModelParityChecker;
import ai.docling.client.tester.model.service.ModelParityIssueReporter;
import ai.docling.core.DoclingDocument;

import io.quarkus.logging.Log;

/**
 * Compares the Java model in docling-core ({@link DoclingDocument} and the types it reaches) with the JSON Schema of docling-core's
 * {@code DoclingDocument}, and reports the differences without failing anything but this command.
 * <p>
 * Exit codes are defined in {@link ModelParityExitCodes}.
 */
@Command(name = "model-parity", mixinStandardHelpOptions = true, description = "Compare the Java DoclingDocument model with the JSON Schema of docling-core's DoclingDocument.")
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
      "-g",
      "--create-github-issue"
  }, description = "Open or update a GitHub issue when the Java model differs, and close it once it matches.", negatable = true, defaultValue = "false")
  boolean createGithubIssue;

  private final ModelParityChecker checker;
  private final ModelParityIssueReporter issueReporter;

  ModelParityCommand(ModelParityChecker checker, ModelParityIssueReporter issueReporter) {
    this.checker = checker;
    this.issueReporter = issueReporter;
  }

  @Override
  public Integer call() {
    try {
      var report = this.checker.check(this.schema, DoclingDocument.class, this.doclingCoreVersion);
      var markdown = report.toMarkdown();

      if (this.reportOutput != null) {
        var parent = this.reportOutput.toAbsolutePath().getParent();

        if (parent != null) {
          Files.createDirectories(parent);
        }

        Files.writeString(this.reportOutput, markdown, StandardCharsets.UTF_8);
      }

      if (report.isInSync()) {
        Log.info(report.summary());
      }
      else {
        Log.warnf("%s%n%n%s", report.summary(), markdown);
      }

      if (this.createGithubIssue) {
        this.issueReporter.report(report);
      }

      return report.isInSync() ? ModelParityExitCodes.OK : ModelParityExitCodes.DRIFT;
    }
    catch (IOException | IllegalArgumentException e) {
      Log.errorf("Model parity check failed: %s", e.getMessage());
      return ModelParityExitCodes.FAILED;
    }
  }
}
