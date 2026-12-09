package ai.docling.client.tester.versions.command;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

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
  }, exitCode = DoclingServeVersionsCommand.EXIT_FAILED)
  void isRegisteredAsASubcommandAndReportsAnUnreadableFile(LaunchResult result) {
    assertThat(result.getOutput())
        .contains("Could not read")
        .contains("does-not-exist.properties");
  }

  @Test
  @Launch(value = {
      "serve-versions",
      "refresh"
  }, exitCode = 2)
  void requiresThePropertiesFile(LaunchResult result) {
    assertThat(result.getErrorOutput())
        .contains("--properties-file");
  }
}
