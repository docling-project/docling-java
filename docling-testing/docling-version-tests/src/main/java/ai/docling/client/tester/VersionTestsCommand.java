package ai.docling.client.tester;

import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Spec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import ai.docling.client.tester.client.RegistryClient;
import ai.docling.client.tester.client.RegistryClientFactory;
import ai.docling.client.tester.domain.Tags;
import ai.docling.client.tester.domain.TagsTestRequest;
import ai.docling.client.tester.domain.TagsTestResults;
import ai.docling.client.tester.parity.command.ModelParityCommand;
import ai.docling.client.tester.parity.command.ModelParityPublishCommand;
import ai.docling.client.tester.service.NamedThreadFactory;
import ai.docling.client.tester.service.TagsTester;
import ai.docling.client.tester.service.results.ResultsHandlers;
import ai.docling.client.tester.versions.command.DoclingServeVersionsCommand;
import ai.docling.client.tester.versions.command.UvVersionOption;
import ai.docling.client.tester.versions.service.VersionMetadataUpdater;
import ai.docling.client.tester.versions.service.VersionMetadataUpdater.UpdateOptions;
import ai.docling.testcontainers.serve.config.DoclingServeContainerConfig;

import io.quarkus.logging.Log;
import io.quarkus.picocli.runtime.annotations.TopCommand;

@TopCommand
@Command(name = "docling-serve-version-tests", mixinStandardHelpOptions = true, subcommands = {
    DoclingServeVersionsCommand.class,
    ModelParityCommand.class,
    ModelParityPublishCommand.class
})
public class VersionTestsCommand implements Callable<Integer> {
  @Option(names = {
      "-p",
      "--parallelism"
  }, required = true, defaultValue = "1", description = "The number of versions to verify in parallel.")
  int parallelism = 1;

  @Option(names = {
      "-i",
      "--image"
  }, required = true, description = "The docling-serve image to fetch", defaultValue = DoclingServeContainerConfig.DOCLING_ORG + "/" + DoclingServeContainerConfig.DOCLING_IMAGE_NAME)
  String image;

  @Option(names = {
      "-r",
      "--registry"
  }, description = "The registry to use", defaultValue = "ghcr.io", required = true)
  String registry;

  @Option(names = {
      "-o",
      "--output"
  }, description = {
      "Output directory",
      "Default: A directory called 'results' in the current directory.",
      "Will be created if it doesn't exist."
  }, defaultValue = "results", required = true)
  Path outputDirectory;

  @Option(names = {
      "-t",
      "--tags"
  }, description = {
      "The tags to test.",
      "If not specified, all versions from <registry>/<image> will be fetched and tested."
  })
  List<String> tagsToTest;

  @Option(names = {
      "-e",
      "--exclude-tags-regex"
  }, description = "A regex to exclude tags. Tags matching this regex will be excluded.", defaultValue = "(?!)" // This pattern never matches anything
  )
  Pattern excludeTagsRegex;

  @Option(names = {
      "-g",
      "--create-github-issue"
  }, description = "Create a GitHub issue if any of the tests fail.", negatable = true)
  boolean createGithubIssue;

  @Option(names = {
      "-c",
      "--cleanup-container-images"
  }, description = "Cleanup the container images after the tests are complete.", negatable = true, defaultValue = "false")
  boolean cleanupContainerImages;

  @Option(names = {
      "--update-default-image"
  }, description = "Update the default Docling Serve tag and tracked package versions in the root gradle.properties.", negatable = true, defaultValue = "false")
  boolean updateDefaultImage;

  @Option(names = {
      "-f",
      "--properties-file"
  }, description = "Path to the root gradle.properties file to update when --update-default-image is enabled.")
  Path propertiesFile;

  @Mixin
  UvVersionOption uvVersion = new UvVersionOption();

  @Option(names = {
      "--dry-run"
  }, description = "Compute the metadata update without modifying the properties file or signaling PR eligibility.", negatable = true, defaultValue = "false")
  boolean dryRun;

  @Option(names = {
      "--metadata-output"
  }, description = {
      "Path to append machine-readable metadata update results as key=value lines for CI/workflow steps (for example, --metadata-output \"$GITHUB_OUTPUT\").",
      "Writes metadata-status, current-tag, selected-tag, update-type, updated, dry-run, and newer-failed-tags so downstream steps can act on the result without parsing logs or results.md."
  })
  Path metadataOutput;

  @Spec
  CommandSpec spec;

  private final RegistryClientFactory clientFactory;
  private final TagsTester versionTester;
  private final ResultsHandlers resultsHandlers;
  private final VersionMetadataUpdater versionMetadataUpdater;

  public VersionTestsCommand(
                             RegistryClientFactory clientFactory, TagsTester versionTester, ResultsHandlers resultsHandlers, VersionMetadataUpdater versionMetadataUpdater) {
    this.clientFactory = clientFactory;
    this.versionTester = versionTester;
    this.resultsHandlers = resultsHandlers;
    this.versionMetadataUpdater = versionMetadataUpdater;
  }

  @Override
  public Integer call() {
    // Checked before any image is tested, so a missing option is a usage error instead of a failure after hours of compatibility tests.
    requireMetadataUpdateOptions();

    var executor = Executors.newFixedThreadPool(this.parallelism, new NamedThreadFactory("VersionTester"));

    try {
      var request = createTestRequest(executor);
      Log.infof("Going to test tags: %s", request.tags());

      var results = this.versionTester.testTags(request);
      Log.debugf("Results: %s", results);

      var runOutputDir = getAndCreateOutputDirectory(results);
      this.resultsHandlers.handleResults(executor, results, runOutputDir);

      var metadataOutcome = this.versionMetadataUpdater.update(
          results, new UpdateOptions(
              this.updateDefaultImage, this.propertiesFile, this.uvVersion.value(), this.dryRun, this.createGithubIssue, this.metadataOutput
          )
      );

      return metadataOutcome.exitCode();
    }
    finally {
      executor.shutdown();
    }
  }

  private void requireMetadataUpdateOptions() {
    if (this.updateDefaultImage) {
      if (this.propertiesFile == null) {
        throw new ParameterException(this.spec.commandLine(), "Missing required option: '--properties-file=<propertiesFile>', needed by --update-default-image");
      }

      this.uvVersion.require(this.spec);
    }
  }

  private Path getAndCreateOutputDirectory(TagsTestResults results) {
    var runResultsDir = this.outputDirectory.resolve("results-%s".formatted(results.timestamp()));
    var exists = Files.exists(runResultsDir);

    if (!exists) {
      Log.debugf("Creating output directory: %s", runResultsDir.toAbsolutePath());

      try {
        Files.createDirectories(runResultsDir);
      }
      catch (IOException e) {
        throw new RuntimeException(e);
      }
    }
    else if (exists && !Files.isDirectory(runResultsDir)) {
      throw new IllegalArgumentException("Output directory [%s] already exists and is not a directory".formatted(runResultsDir.toAbsolutePath()));
    }

    return runResultsDir;
  }

  private TagsTestRequest createTestRequest(Executor executor) {
    var requestBuilder = TagsTestRequest.builder()
        .registry(this.registry)
        .image(this.image)
        .cleanupContainerImages(this.cleanupContainerImages)
        .executor(executor);

    Stream<String> tagsToTest;

    if ((this.tagsToTest != null) && !this.tagsToTest.isEmpty()) {
      // User passed in the set of tags to test
      tagsToTest = this.tagsToTest.stream();
    }
    else {
      // Fetch the tags
      Log.infof("Fetching tags for %s/%s", this.registry, this.image);
      var registryClient = this.clientFactory.getRegistryClient(this.registry);
      var tags = getTags(registryClient);
      Log.debugf("[%s] Got tags: %s", this.registry, tags);

      var versionTags = tags.getVersionTags();
      Log.infof("[%s] Got version tags: %s", this.registry, versionTags);
      tagsToTest = versionTags.stream();
    }

    return requestBuilder
        .tags(tagsToTest.filter(this.excludeTagsRegex.asMatchPredicate().negate()).toList())
        .build();
  }

  private Tags getTags(RegistryClient registryClient) {
    Log.info("Getting tags");

    var token = registryClient.getTokenForImage(this.image);
    return registryClient.getTags(this.image, token);
  }
}
