package ai.docling.client.tester.parity.command;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.Callable;

import ai.docling.client.tester.parity.domain.ModelParityExitCodes;
import ai.docling.client.tester.parity.domain.ModelParityReport;
import ai.docling.client.tester.parity.service.ModelParityChecker;
import ai.docling.client.tester.parity.service.ModelParityResults;
import ai.docling.core.DoclingDocument;

import io.quarkus.logging.Log;

/**
 * Compares the Java model in docling-core ({@link DoclingDocument} and the types it reaches) with the JSON Schema of docling-core's
 * {@code DoclingDocument}.
 * <p>
 * By default this is a strict check that fails with {@link ModelParityExitCodes#DRIFT} when there are drift findings; notes alone never fail it. With
 * {@code --report-only} it succeeds with findings, so only an operational error (an unreadable schema, an output that can't be written) fails it. It
 * never calls GitHub: {@link ModelParityPublishCommand} publishes the saved result. Exit codes are defined in {@link ModelParityExitCodes}.
 */
@Command(name = "model-parity", mixinStandardHelpOptions = true, description = {
    "Compare the Java DoclingDocument model with the JSON Schema of docling-core's DoclingDocument.",
    "Exits with 10 when there are drift findings (notes alone don't fail the check), or 0 with --report-only.",
    "Exits with 11 when the check itself fails: the schema can't be read, or an output can't be written."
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
      "--result-output"
  }, description = "Write the report as JSON to this file, for model-parity-publish. Parent directories are created.")
  Path resultOutput;

  @Option(names = {
      "--metadata-output"
  }, description = {
      "Append report-path, result-path, drift-count, note-count and has-findings as key=value lines (for example, --metadata-output \"$GITHUB_OUTPUT\").",
      "Needs --report-output and --result-output."
  })
  Path metadataOutput;

  @Option(names = {
      "--report-only"
  }, description = "Succeed even when there are drift findings, as the weekly report does. Operational errors still exit with 11.", negatable = true, defaultValue = "false")
  boolean reportOnly;

  private final ModelParityChecker checker;
  private final ModelParityResults results;

  ModelParityCommand(ModelParityChecker checker, ModelParityResults results) {
    this.checker = checker;
    this.results = results;
  }

  @Override
  public Integer call() {
    if ((this.metadataOutput != null) && ((this.reportOutput == null) || (this.resultOutput == null))) {
      Log.error("--metadata-output needs --report-output and --result-output");
      return ModelParityExitCodes.FAILED;
    }

    ModelParityReport report;

    try {
      report = this.checker.check(this.schema, DoclingDocument.class, this.doclingCoreVersion);
      writeReport(report);

      if (this.resultOutput != null) {
        this.results.write(report, this.resultOutput);
      }

      writeMetadata(report);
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

  // Written last, so a workflow only sees the outputs once both files are complete.
  private void writeMetadata(ModelParityReport report) throws IOException {
    if (this.metadataOutput == null) {
      return;
    }

    var lines = """
        report-path=%s
        result-path=%s
        drift-count=%d
        note-count=%d
        has-findings=%s
        """
        .formatted(
            this.reportOutput.toAbsolutePath(), this.resultOutput.toAbsolutePath(), report.drift().size(), report.notes().size(), !report.isInSync());
    Files.writeString(this.metadataOutput, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
  }
}
