package ai.docling.client.tester.versions.command;

import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

import java.nio.file.Path;
import java.util.concurrent.Callable;

import ai.docling.client.tester.versions.client.RepositoryFileUnavailableException;
import ai.docling.client.tester.versions.domain.VersionMetadataException;
import ai.docling.client.tester.versions.domain.VersionMetadataExitCodes;
import ai.docling.client.tester.versions.service.DoclingServeVersionsService;

import io.quarkus.logging.Log;

/**
 * Metadata-only entry point that refreshes or verifies the generated Docling Serve versions in the root {@code gradle.properties}.
 * It runs inside the Quarkus runtime so the retried upstream file fetches are the same code the weekly run uses, and it never starts the compatibility
 * tests or any container.
 * <p>
 * Exit codes are defined in {@link VersionMetadataExitCodes}.
 */
@Command(name = "serve-versions", mixinStandardHelpOptions = true, description = "Refresh or verify the Python and package versions generated from the current tag's .python-version and uv.lock.")
public class DoclingServeVersionsCommand implements Callable<Integer> {
  // Given in lower case on the command line; PicocliConfig enables case-insensitive enum values.
  enum Operation {
    REFRESH,
    VERIFY
  }

  @Parameters(index = "0", paramLabel = "refresh|verify", description = "refresh rewrites the generated block in gradle.properties. verify reports drift without writing.")
  Operation operation;

  @Option(names = {
      "-f",
      "--properties-file"
  }, required = true, description = "The root gradle.properties file.")
  Path propertiesFile;

  @Mixin
  UvVersionOption uvVersion = new UvVersionOption();

  @Spec
  CommandSpec spec;

  private final DoclingServeVersionsService service;

  DoclingServeVersionsCommand(DoclingServeVersionsService service) {
    this.service = service;
  }

  @Override
  public Integer call() {
    try {
      return switch (this.operation) {
        case REFRESH ->
            refresh();
        case VERIFY ->
            verify();
      };
    }
    catch (RepositoryFileUnavailableException e) {
      Log.error(e.getMessage());
      return VersionMetadataExitCodes.UNAVAILABLE;
    }
    catch (VersionMetadataException e) {
      Log.error(e.getMessage());
      return VersionMetadataExitCodes.FAILED;
    }
  }

  private int refresh() {
    var result = this.service.refresh(this.propertiesFile, this.uvVersion.require(this.spec));

    for (var property : result.versions().properties()) {
      Log.infof("  %s=%s", property.name(), property.value());
    }

    return VersionMetadataExitCodes.OK;
  }

  private int verify() {
    var result = this.service.verify(this.propertiesFile, this.uvVersion.require(this.spec));

    if (result.isCurrent()) {
      Log.infof("The generated Docling Serve versions match the upstream files of %s", result.tag());
    }
    else {
      Log.errorf("The generated Docling Serve versions differ from the upstream files of %s. Run :docling-version-tests:refreshDoclingServeVersions.", result.tag());

      for (var difference : result.differences()) {
        Log.errorf("  %s", difference);
      }
    }

    return result.isCurrent() ? VersionMetadataExitCodes.OK : VersionMetadataExitCodes.DRIFT;
  }
}
