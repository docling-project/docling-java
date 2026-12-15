package ai.docling.client.tester.parity.command;

import static org.assertj.core.api.Assertions.assertThat;

import picocli.CommandLine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ai.docling.client.tester.parity.domain.ModelParityExitCodes;

import io.quarkus.test.junit.main.Launch;
import io.quarkus.test.junit.main.LaunchResult;
import io.quarkus.test.junit.main.QuarkusMainLauncher;
import io.quarkus.test.junit.main.QuarkusMainTest;

@QuarkusMainTest
class ModelParityCommandLaunchTests {
  @Test
  @Launch(value = {
      "model-parity",
      "--schema",
      "build/does-not-exist.json",
      "--docling-core-version",
      "2.108.0"
  }, exitCode = ModelParityExitCodes.FAILED)
  void isRegisteredAsASubcommandAndReportsAnUnreadableSchema(LaunchResult result) {
    assertThat(result.getOutput())
        .contains("Model parity check failed")
        .contains("does-not-exist.json");
  }

  @Test
  @Launch(value = {
      "model-parity",
      "--schema",
      "build/does-not-exist.json"
  }, exitCode = CommandLine.ExitCode.USAGE)
  void requiresTheDoclingCoreVersion(LaunchResult result) {
    assertThat(result.getErrorOutput())
        .contains("--docling-core-version");
  }

  @Test
  void reportsMalformedJson(QuarkusMainLauncher launcher, @TempDir Path directory) throws IOException {
    var schema = Files.writeString(directory.resolve("Malformed.json"), "{\"title\": \"DoclingDocument\", \"properties\": {");

    var result = launcher.launch("model-parity", "--schema", schema.toString(), "--docling-core-version", "2.108.0");

    assertThat(result.exitCode()).isEqualTo(ModelParityExitCodes.FAILED);
    assertThat(result.getOutput()).contains("Model parity check failed");
  }

  @Test
  void succeedsWithDriftInReportOnlyMode(QuarkusMainLauncher launcher, @TempDir Path directory) throws IOException {
    var schema = Files.writeString(directory.resolve("ReportOnly.json"), """
        {"title": "DoclingDocument", "required": ["name"], "properties": {"name": {"type": "string"}, "summary": {"type": "string"}}}
        """);

    var result = launcher.launch("model-parity", "--schema", schema.toString(), "--docling-core-version", "2.108.0", "--report-only");

    assertThat(result.exitCode()).isEqualTo(ModelParityExitCodes.OK);
  }

  @Test
  void writesTheReportAndExitsWithDriftWhenTheModelDiffers(QuarkusMainLauncher launcher, @TempDir Path directory) throws IOException {
    var schema = Files.writeString(directory.resolve("DoclingDocument.json"), """
        {"title": "DoclingDocument", "required": ["name"], "properties": {"name": {"type": "string"}, "summary": {"type": "string"}}}
        """);
    var report = directory.resolve("report/model-parity.md");

    var result = launcher.launch("model-parity", "--schema", schema.toString(), "--docling-core-version", "2.108.0", "--report-output", report.toString());

    assertThat(result.exitCode()).isEqualTo(ModelParityExitCodes.DRIFT);
    assertThat(report).content()
        .startsWith("## Java model parity with docling-core 2.108.0")
        .contains("| `DoclingDocument` | `summary` | `string` | - |");
  }

  @Test
  void registersPublishAndRejectsAMissingResult(QuarkusMainLauncher launcher, @TempDir Path directory) {
    var result = launcher.launch("model-parity-publish", "--result", directory.resolve("missing.json").toString());

    assertThat(result.exitCode()).isEqualTo(ModelParityExitCodes.FAILED);
    assertThat(result.getOutput()).contains("Could not read the model parity result");
  }
}
