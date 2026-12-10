package ai.docling.client.tester;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Singleton;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ai.docling.client.tester.VersionTestsCommandMetadataTests.MetadataTestProfile;
import ai.docling.client.tester.domain.TagTestResult;
import ai.docling.client.tester.domain.TagTestResult.Result;
import ai.docling.client.tester.domain.TagsTestRequest;
import ai.docling.client.tester.domain.TagsTestResults;
import ai.docling.client.tester.service.TagsTester;
import ai.docling.client.tester.versions.VersionFixtures;
import ai.docling.client.tester.versions.client.DoclingServeRepositoryClient;
import ai.docling.client.tester.versions.client.RepositoryFileRejectedException;
import ai.docling.client.tester.versions.client.RepositoryFileUnavailableException;
import ai.docling.client.tester.versions.client.UvRepositoryClient;
import ai.docling.client.tester.versions.domain.VersionMetadataExitCodes;

import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.junit.main.QuarkusMainLauncher;
import io.quarkus.test.junit.main.QuarkusMainTest;

@QuarkusMainTest
@TestProfile(MetadataTestProfile.class)
class VersionTestsCommandMetadataTests {
  @Test
  void runsCompatibilityHandlersBeforeExitingNonZeroOnLookupFailure(QuarkusMainLauncher launcher, @TempDir Path tempDir) throws IOException {
    var outputDir = tempDir.resolve("results");
    var propertiesFile = tempDir.resolve("gradle.properties");
    var metadataOutput = tempDir.resolve("metadata-output.txt");
    Files.writeString(propertiesFile, VersionFixtures.expectedProperties(), StandardCharsets.ISO_8859_1);
    var originalBytes = Files.readAllBytes(propertiesFile);

    var result = launcher.launch(
        "-t", "v1.42.0", "-t", "v1.43.0", "-o", outputDir.toString(), "--update-default-image", "--properties-file", propertiesFile
            .toString(), "--uv-version", VersionFixtures.UV_VERSION, "--metadata-output", metadataOutput
                .toString()
    );

    assertThat(result.exitCode())
        .isEqualTo(VersionMetadataExitCodes.FAILED);

    assertThat(propertiesFile)
        .hasBinaryContent(originalBytes);

    assertThat(findResultsMarkdown(outputDir))
        .isPresent()
        .get()
        .satisfies(md -> assertThat(md).content().contains("v1.42.0").contains("v1.43.0"));

    assertThat(Files.readString(metadataOutput))
        .contains("metadata-status=lookup-failed\n")
        .contains("current-tag=v1.41.0\n")
        .contains("selected-tag=v1.43.0\n")
        .contains("updated=false\n");
  }

  @Test
  void runsCompatibilityHandlersBeforeExitingWithUnavailableCodeOnTransientFailure(QuarkusMainLauncher launcher, @TempDir Path tempDir) throws IOException {
    var outputDir = tempDir.resolve("results");
    var propertiesFile = tempDir.resolve("gradle.properties");
    var metadataOutput = tempDir.resolve("metadata-output.txt");
    Files.writeString(propertiesFile, VersionFixtures.expectedProperties(), StandardCharsets.ISO_8859_1);
    var originalBytes = Files.readAllBytes(propertiesFile);

    var result = launcher.launch(
        "-t", "v1.44.0", "-o", outputDir.toString(), "--update-default-image", "--properties-file", propertiesFile
            .toString(), "--uv-version", VersionFixtures.UV_VERSION, "--metadata-output", metadataOutput.toString()
    );

    assertThat(result.exitCode())
        .isEqualTo(VersionMetadataExitCodes.UNAVAILABLE);

    assertThat(propertiesFile)
        .hasBinaryContent(originalBytes);

    assertThat(findResultsMarkdown(outputDir))
        .isPresent();

    assertThat(Files.readString(metadataOutput))
        .contains("metadata-status=lookup-transient\n")
        .contains("selected-tag=v1.44.0\n")
        .contains("updated=false\n");
  }

  @Test
  void bumpsPropertiesFileAndWritesOutputsOnSuccess(QuarkusMainLauncher launcher, @TempDir Path tempDir) throws IOException {
    var outputDir = tempDir.resolve("results");
    var propertiesFile = tempDir.resolve("gradle.properties");
    var metadataOutput = tempDir.resolve("metadata-output.txt");
    Files.writeString(propertiesFile, VersionFixtures.expectedProperties(), StandardCharsets.ISO_8859_1);

    var result = launcher.launch(
        "-t", "v1.42.0", "-o", outputDir.toString(), "--update-default-image", "--properties-file", propertiesFile
            .toString(), "--uv-version", VersionFixtures.UV_VERSION, "--metadata-output", metadataOutput.toString()
    );

    assertThat(result.exitCode())
        .isEqualTo(VersionMetadataExitCodes.OK);

    assertThat(Files.readString(propertiesFile, StandardCharsets.ISO_8859_1))
        .isEqualTo(VersionFixtures.expectedProperties().replace("doclingServeTag=v1.41.0", "doclingServeTag=v1.42.0"));

    assertThat(Files.readString(metadataOutput))
        .isEqualTo("""
            metadata-status=ok
            current-tag=v1.41.0
            selected-tag=v1.42.0
            update-type=bump
            updated=true
            dry-run=false
            newer-failed-tags=
            """);

    assertThat(findResultsMarkdown(outputDir))
        .isPresent();
  }

  @Test
  void requiresAUvVersionBeforeTestingWhenUpdatingTheDefaultImage(QuarkusMainLauncher launcher, @TempDir Path tempDir) throws IOException {
    var outputDir = tempDir.resolve("results");
    var propertiesFile = tempDir.resolve("gradle.properties");
    Files.writeString(propertiesFile, VersionFixtures.expectedProperties(), StandardCharsets.ISO_8859_1);
    var originalBytes = Files.readAllBytes(propertiesFile);

    var result = launcher.launch("-t", "v1.42.0", "-o", outputDir.toString(), "--update-default-image", "--properties-file", propertiesFile.toString());

    assertThat(result.exitCode())
        .isEqualTo(2);

    assertThat(result.getOutput() + result.getErrorOutput())
        .contains("Missing required option: '--uv-version=<uvVersion>'");

    assertThat(propertiesFile)
        .hasBinaryContent(originalBytes);

    // No image was tested, so no results were written
    assertThat(outputDir)
        .doesNotExist();
  }

  @Test
  void requiresAPropertiesFileBeforeTestingWhenUpdatingTheDefaultImage(QuarkusMainLauncher launcher, @TempDir Path tempDir) {
    var outputDir = tempDir.resolve("results");

    var result = launcher.launch("-t", "v1.42.0", "-o", outputDir.toString(), "--update-default-image", "--uv-version", VersionFixtures.UV_VERSION);

    assertThat(result.exitCode())
        .isEqualTo(2);

    assertThat(result.getOutput() + result.getErrorOutput())
        .contains("Missing required option: '--properties-file=<propertiesFile>', needed by --update-default-image");

    assertThat(outputDir)
        .doesNotExist();
  }

  @Test
  void rejectsAMalformedUvVersion(QuarkusMainLauncher launcher, @TempDir Path tempDir) {
    var result = launcher.launch("-t", "v1.42.0", "-o", tempDir.resolve("results").toString(), "--uv-version", "latest");

    assertThat(result.exitCode())
        .isEqualTo(2);

    assertThat(result.getOutput() + result.getErrorOutput())
        .contains("'latest' is not a uv release version");
  }

  private static java.util.Optional<Path> findResultsMarkdown(Path outputDir) throws IOException {
    try (var stream = Files.walk(outputDir)) {
      return stream
          .filter(path -> path.getFileName().toString().equals("results.md"))
          .findFirst();
    }
  }

  public static class MetadataTestProfile implements QuarkusTestProfile {
    @Override
    public Set<Class<?>> getEnabledAlternatives() {
      return Set.of(StubTagsTester.class, StubRepositoryClient.class, StubUvRepositoryClient.class);
    }

  }

  @Singleton
  @Alternative
  public static class StubTagsTester extends TagsTester {
    @Override
    public TagsTestResults testTags(TagsTestRequest request) {
      var results = request.tags().stream()
          .map(tag -> TagTestResult.builder()
              .tag(tag)
              .result(Result.success("Passed"))
              .build())
          .toList();

      return TagsTestResults.from(request)
          .setResults(results)
          .build();
    }
  }

  @Singleton
  @Alternative
  public static class StubUvRepositoryClient extends UvRepositoryClient {
    StubUvRepositoryClient() {
      super(null);
    }

    @Override
    public String fetchPythonDownloads(String uvVersion) {
      return VersionFixtures.pythonDownloads();
    }
  }

  @Singleton
  @Alternative
  public static class StubRepositoryClient extends DoclingServeRepositoryClient {
    StubRepositoryClient() {
      super(null);
    }

    @Override
    public String fetchPythonVersion(String tag) {
      return "3.12\n";
    }

    @Override
    public String fetchLockfile(String tag) {
      return switch (tag) {
        case "v1.42.0" ->
            VersionFixtures.lockfile();
        case "v1.43.0" ->
            throw new RepositoryFileRejectedException(tag, "uv.lock", 404);
        case "v1.44.0" ->
            throw new RepositoryFileUnavailableException(tag, "uv.lock", "HTTP 503", null);
        default ->
            VersionFixtures.lockfile();
      };
    }
  }
}
