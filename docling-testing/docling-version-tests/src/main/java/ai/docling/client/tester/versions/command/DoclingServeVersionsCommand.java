package ai.docling.client.tester.versions.command;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.nio.file.Path;
import java.util.concurrent.Callable;

import ai.docling.client.tester.versions.client.LockfileUnavailableException;
import ai.docling.client.tester.versions.domain.VersionMetadataException;
import ai.docling.client.tester.versions.service.DoclingServeVersionsService;

import io.quarkus.logging.Log;

/**
 * Metadata-only entry point that refreshes or verifies the generated Docling Serve package versions in the root {@code gradle.properties}.
 * It runs inside the Quarkus runtime so the retried lockfile fetch is the same code the weekly run uses, and it never starts the compatibility
 * tests or any container.
 * <p>
 * Exit codes: {@value #EXIT_OK} success, {@value #EXIT_DRIFT} the file differs from the expected block (verify only), {@value #EXIT_FAILED} a
 * validation or lookup failure, {@value #EXIT_UNAVAILABLE} the lockfile stayed unavailable after the retries.
 */
@Command(name = "serve-versions", mixinStandardHelpOptions = true, description = "Refresh or verify the Docling Serve package versions generated from the current tag's uv.lock.")
public class DoclingServeVersionsCommand implements Callable<Integer> {
  static final int EXIT_OK = 0;
  static final int EXIT_DRIFT = 1;
  static final int EXIT_FAILED = 2;
  static final int EXIT_UNAVAILABLE = 3;

  enum Operation {
    refresh,
    verify
  }

  @Parameters(index = "0", description = "The operation to run: ${COMPLETION-CANDIDATES}. Refresh rewrites the generated block. Verify reports drift without writing.")
  Operation operation;

  @Option(names = {
      "-f",
      "--properties-file"
  }, required = true, description = "The root gradle.properties file.")
  Path propertiesFile;

  private final DoclingServeVersionsService service;

  DoclingServeVersionsCommand(DoclingServeVersionsService service) {
    this.service = service;
  }

  @Override
  public Integer call() {
    try {
      return switch (this.operation) {
        case refresh ->
            refresh();
        case verify ->
            verify();
      };
    }
    catch (LockfileUnavailableException e) {
      Log.error(e.getMessage());
      return EXIT_UNAVAILABLE;
    }
    catch (VersionMetadataException e) {
      Log.error(e.getMessage());
      return EXIT_FAILED;
    }
  }

  private int refresh() {
    var result = this.service.refresh(this.propertiesFile);

    result.packages()
        .forEach(resolved -> Log.infof("  %s -> %s=%s", resolved.name(), resolved.propertyName(), resolved.version()));

    return EXIT_OK;
  }

  private int verify() {
    var result = this.service.verify(this.propertiesFile);

    if (result.isCurrent()) {
      Log.infof("The generated Docling Serve package versions match the uv.lock of %s", result.tag());
    }
    else {
      Log.errorf("The generated Docling Serve package versions differ from the uv.lock of %s. Run :docling-version-tests:refreshDoclingServeVersions.", result.tag());
      result.differences()
          .forEach(difference -> Log.errorf("  %s", difference));
    }

    return result.isCurrent() ? EXIT_OK : EXIT_DRIFT;
  }
}
