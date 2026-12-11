package ai.docling.client.tester.versions.command;

import static org.assertj.core.api.Assertions.assertThat;

import picocli.CommandLine;

import org.junit.jupiter.api.Test;

import ai.docling.client.tester.versions.domain.VersionMetadataExitCodes;

import io.quarkus.test.junit.main.Launch;
import io.quarkus.test.junit.main.LaunchResult;
import io.quarkus.test.junit.main.QuarkusMainTest;

@QuarkusMainTest
class DoclingServeVersionsCommandLaunchTests {
  @Test
  @Launch(value = {
      "serve-versions",
      "verify",
      "--properties-file",
      "build/does-not-exist.properties",
      "--uv-version",
      "0.13.13"
  }, exitCode = VersionMetadataExitCodes.FAILED)
  void isRegisteredAsASubcommandAndReportsAnUnreadableFile(LaunchResult result) {
    assertThat(result.getOutput())
        .contains("Could not read")
        .contains("does-not-exist.properties");
  }

  @Test
  @Launch(value = {
      "serve-versions",
      "refresh"
  }, exitCode = CommandLine.ExitCode.USAGE)
  void requiresThePropertiesFileAndReportsAUsageErrorDistinctFromAFailure(LaunchResult result) {
    assertThat(result.getErrorOutput())
        .contains("--properties-file");
  }

  @Test
  @Launch(value = {
      "serve-versions",
      "VERIFY",
      "-f",
      "build/does-not-exist.properties",
      "--uv-version",
      "0.13.13"
  }, exitCode = VersionMetadataExitCodes.FAILED)
  void acceptsTheOperationInAnyCase(LaunchResult result) {
    assertThat(result.getOutput())
        .contains("Could not read");
  }

  @Test
  @Launch(value = {
      "serve-versions",
      "bogus",
      "-f",
      "build/does-not-exist.properties"
  }, exitCode = CommandLine.ExitCode.USAGE)
  void rejectsAnUnknownOperationAsAUsageError(LaunchResult result) {
    assertThat(result.getErrorOutput())
        .contains("bogus");
  }

  @Test
  @Launch(value = {
      "serve-versions",
      "verify",
      "-f",
      "build/does-not-exist.properties"
  }, exitCode = CommandLine.ExitCode.USAGE)
  void requiresTheUvVersion(LaunchResult result) {
    assertThat(result.getErrorOutput())
        .contains("--uv-version");
  }

  @Test
  @Launch(value = {
      "serve-versions",
      "verify",
      "-f",
      "build/does-not-exist.properties",
      "--uv-version",
      "latest"
  }, exitCode = CommandLine.ExitCode.USAGE)
  void rejectsAMalformedUvVersionAsAUsageError(LaunchResult result) {
    assertThat(result.getErrorOutput())
        .contains("'latest' is not a uv release version");
  }
}
