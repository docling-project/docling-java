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
      "build/does-not-exist.properties"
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
      "build/does-not-exist.properties"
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
}
