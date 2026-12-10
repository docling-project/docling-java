package ai.docling.client.tester.versions.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Objects;

import jakarta.enterprise.context.ApplicationScoped;

import org.jspecify.annotations.Nullable;

import ai.docling.client.tester.domain.TagsTestResults;
import ai.docling.client.tester.versions.client.RepositoryFileUnavailableException;
import ai.docling.client.tester.versions.domain.TagSelection;
import ai.docling.client.tester.versions.domain.UvVersion;
import ai.docling.client.tester.versions.domain.VersionMetadataException;
import ai.docling.client.tester.versions.domain.VersionMetadataExitCodes;
import ai.docling.client.tester.versions.service.DoclingServeVersionsService.LoadedVersionProperties;
import ai.docling.client.tester.versions.service.DoclingServeVersionsService.ReconcileResult;
import ai.docling.testcontainers.serve.config.DoclingServeContainerConfig;

import io.quarkus.logging.Log;

/**
 * Reconciles {@code doclingServeTag} and tracked package versions in the root {@code gradle.properties} from in-memory compatibility test results,
 * appends machine-readable {@code key=value} outputs ({@code metadata-status}, {@code current-tag}, {@code selected-tag}, {@code update-type},
 * {@code updated}, {@code dry-run}, {@code newer-failed-tags}) for CI workflow steps such as {@code $GITHUB_OUTPUT}, and opens a deduplicated
 * GitHub issue on deterministic candidate-tag lookup failures.
 */
@ApplicationScoped
public class VersionMetadataUpdater {
  private static final String OFFICIAL_REGISTRY = "ghcr.io";
  private static final String OFFICIAL_IMAGE = DoclingServeContainerConfig.DOCLING_ORG + "/" + DoclingServeContainerConfig.DOCLING_IMAGE_NAME;

  private final DoclingServeVersionsService versionsService;
  private final VersionMetadataIssueReporter issueReporter;

  public VersionMetadataUpdater(DoclingServeVersionsService versionsService, VersionMetadataIssueReporter issueReporter) {
    this.versionsService = versionsService;
    this.issueReporter = issueReporter;
  }

  public UpdateOutcome update(TagsTestResults results, UpdateOptions options) {
    var outcome = executeUpdate(results, options);

    if (options.metadataOutput() != null) {
      writeMetadataOutput(options.metadataOutput(), outcome);
    }

    return outcome;
  }

  private UpdateOutcome executeUpdate(TagsTestResults results, UpdateOptions options) {
    if (!options.updateDefaultImage()) {
      Log.info("Default image metadata update is disabled. Skipping.");
      return skippedOutcome(options.dryRun());
    }
    else if (!OFFICIAL_REGISTRY.equals(results.registry()) || !OFFICIAL_IMAGE.equals(results.image())) {
      Log.infof("Skipping default image metadata update for non-official image %s/%s.", results.registry(), results.image());
      return skippedOutcome(options.dryRun());
    }
    else if (options.propertiesFile() == null) {
      Log.error("--properties-file is required when --update-default-image is enabled.");
      return failedOutcome("", "", options.dryRun(), List.of());
    }
    else if (options.uvVersion() == null) {
      Log.error("--uv-version is required when --update-default-image is enabled.");
      return failedOutcome("", "", options.dryRun(), List.of());
    }
    else {
      return reconcileOfficialImage(results, options);
    }
  }

  private UpdateOutcome reconcileOfficialImage(TagsTestResults results, UpdateOptions options) {
    try {
      var loaded = this.versionsService.load(options.propertiesFile());
      var selection = TagSelection.select(loaded.properties().tag(), results);

      return reconcileSelection(loaded, selection, options);
    }
    catch (VersionMetadataException e) {
      // Only loading the file or selecting the tag gets here; reconcileSelection handles its own lookup failures.
      Log.error(e.getMessage());
      return failedOutcome("", "", options.dryRun(), List.of());
    }
  }

  private UpdateOutcome reconcileSelection(LoadedVersionProperties loaded, TagSelection selection, UpdateOptions options) {
    try {
      var reconciled = this.versionsService.reconcile(loaded, selection.selectedTag(), options.dryRun(), Objects.requireNonNull(options.uvVersion()));
      var updateType = determineUpdateType(reconciled);
      var updated = reconciled.isChanged() && !options.dryRun();
      logSuccess(loaded.path(), reconciled, updateType, selection.newerFailedTags());

      return new UpdateOutcome(
          MetadataStatus.OK, selection.currentTag(), selection.selectedTag(), updateType, updated, options.dryRun(), selection.newerFailedTags(), VersionMetadataExitCodes.OK
      );
    }
    catch (RepositoryFileUnavailableException e) {
      Log.errorf("Transient failure resolving uv.lock for tag %s after retries: %s", selection.selectedTag(), e.getMessage());

      return new UpdateOutcome(
          MetadataStatus.LOOKUP_TRANSIENT, selection.currentTag(), selection.selectedTag(), UpdateType.NONE, false, options.dryRun(), selection
              .newerFailedTags(), VersionMetadataExitCodes.UNAVAILABLE
      );
    }
    catch (VersionMetadataException e) {
      Log.errorf("Failed to resolve package versions for tag %s: %s", selection.selectedTag(), e.getMessage());

      if (selection.isBump() && options.createGithubIssue() && !options.dryRun()) {
        reportCandidateFailure(selection.selectedTag(), e);
      }

      return failedOutcome(selection.currentTag(), selection.selectedTag(), options.dryRun(), selection.newerFailedTags());
    }
  }

  private void reportCandidateFailure(String candidateTag, VersionMetadataException failure) {
    // Reporting is best effort: github-api raises I/O failures while paging as the unchecked GHException, so runtime exceptions are caught too.
    try {
      this.issueReporter.reportCandidateFailure(candidateTag, failure);
    }
    catch (IOException | RuntimeException e) {
      Log.errorf(e, "Failed to report version-metadata GitHub issue for candidate tag %s", candidateTag);
    }
  }

  private static UpdateType determineUpdateType(ReconcileResult reconciled) {
    if (reconciled.isTagChanged()) {
      return UpdateType.BUMP;
    }
    else if (reconciled.isChanged()) {
      return UpdateType.REFRESH;
    }
    else {
      return UpdateType.NONE;
    }
  }

  private static void logSuccess(Path path, ReconcileResult reconciled, UpdateType updateType, List<String> newerFailedTags) {
    if (reconciled.isDryRun()) {
      if (updateType == UpdateType.BUMP) {
        Log.infof("[dry run] Would bump doclingServeTag %s -> %s in %s", reconciled.currentTag(), reconciled.selectedTag(), path);
      }
      else if (updateType == UpdateType.REFRESH) {
        Log.infof("[dry run] Would refresh generated Docling Serve package versions in %s for tag %s", path, reconciled.selectedTag());
      }
      else {
        Log.infof("[dry run] %s is already current for tag %s", path, reconciled.selectedTag());
      }

      for (var difference : reconciled.packageDifferences()) {
        Log.infof("[dry run]   %s", difference);
      }
    }
    else if (updateType == UpdateType.BUMP) {
      Log.infof("Bumped doclingServeTag %s -> %s and reconciled package versions in %s", reconciled.currentTag(), reconciled.selectedTag(), path);
    }
    else if (updateType == UpdateType.REFRESH) {
      Log.infof("Refreshed generated Docling Serve package versions in %s for tag %s", path, reconciled.selectedTag());
    }
    else {
      Log.infof("The generated Docling Serve tag and package versions in %s are already current for tag %s", path, reconciled.selectedTag());
    }

    if (!newerFailedTags.isEmpty()) {
      Log.infof("Newer same-major tags that did not pass: %s", String.join(",", newerFailedTags));
    }
  }

  private static void writeMetadataOutput(Path outputFile, UpdateOutcome outcome) {
    var path = outputFile.toAbsolutePath();

    try {
      var parent = path.getParent();

      if (parent != null) {
        Files.createDirectories(parent);
      }

      var content = """
          metadata-status=%s
          current-tag=%s
          selected-tag=%s
          update-type=%s
          updated=%s
          dry-run=%s
          newer-failed-tags=%s
          """.formatted(
          outcome.status().value(), outcome.currentTag(), outcome.selectedTag(), outcome.updateType().value(), outcome.updated(), outcome.dryRun(), String.join(",", outcome
              .newerFailedTags())
      );

      Files.writeString(path, content, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
    catch (IOException e) {
      throw new MetadataOutputException(path, e);
    }
  }

  private static UpdateOutcome skippedOutcome(boolean dryRun) {
    return new UpdateOutcome(MetadataStatus.SKIPPED, "", "", UpdateType.NONE, false, dryRun, List.of(), VersionMetadataExitCodes.OK);
  }

  private static UpdateOutcome failedOutcome(String currentTag, String selectedTag, boolean dryRun, List<String> newerFailedTags) {
    return new UpdateOutcome(MetadataStatus.LOOKUP_FAILED, currentTag, selectedTag, UpdateType.NONE, false, dryRun, newerFailedTags, VersionMetadataExitCodes.FAILED);
  }

  public enum MetadataStatus {
    OK("ok"),
    SKIPPED("skipped"),
    LOOKUP_FAILED("lookup-failed"),
    LOOKUP_TRANSIENT("lookup-transient");

    private final String value;

    MetadataStatus(String value) {
      this.value = value;
    }

    public String value() {
      return this.value;
    }
  }

  public enum UpdateType {
    BUMP("bump"),
    REFRESH("refresh"),
    NONE("none");

    private final String value;

    UpdateType(String value) {
      this.value = value;
    }

    public String value() {
      return this.value;
    }
  }

  public record UpdateOptions(
      boolean updateDefaultImage,
      @Nullable Path propertiesFile,
      @Nullable UvVersion uvVersion,
      boolean dryRun,
      boolean createGithubIssue,
      @Nullable Path metadataOutput) {
  }

  public record UpdateOutcome(
      MetadataStatus status,
      String currentTag,
      String selectedTag,
      UpdateType updateType,
      boolean updated,
      boolean dryRun,
      List<String> newerFailedTags,
      int exitCode) {
    public UpdateOutcome {
      newerFailedTags = List.copyOf(newerFailedTags);
    }
  }
}
