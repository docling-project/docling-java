package ai.docling.client.tester.versions.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kohsuke.github.GHException;

import ai.docling.client.tester.domain.TagTestResult;
import ai.docling.client.tester.domain.TagTestResult.Result;
import ai.docling.client.tester.domain.TagsTestResults;
import ai.docling.client.tester.versions.VersionFixtures;
import ai.docling.client.tester.versions.client.DoclingServeRepositoryClient;
import ai.docling.client.tester.versions.client.RepositoryFileUnavailableException;
import ai.docling.client.tester.versions.domain.LockedPackageNotFoundException;
import ai.docling.client.tester.versions.domain.VersionMetadataExitCodes;
import ai.docling.client.tester.versions.service.VersionMetadataUpdater.MetadataStatus;
import ai.docling.client.tester.versions.service.VersionMetadataUpdater.UpdateOptions;
import ai.docling.client.tester.versions.service.VersionMetadataUpdater.UpdateOutcome;
import ai.docling.client.tester.versions.service.VersionMetadataUpdater.UpdateType;

class VersionMetadataUpdaterTests {
  private static final String OFFICIAL_REGISTRY = "ghcr.io";
  private static final String OFFICIAL_IMAGE = "docling-project/docling-serve";

  @TempDir
  Path directory;

  DoclingServeRepositoryClient repositoryClient;
  VersionMetadataIssueReporter issueReporter;
  VersionMetadataUpdater updater;
  Path propertiesFile;
  Path metadataOutput;

  @BeforeEach
  void setUp() {
    var resolvers = new VersionResolvers();
    this.repositoryClient = resolvers.repositoryClient;
    this.issueReporter = mock(VersionMetadataIssueReporter.class);
    var versionsService = resolvers.service();
    this.updater = new VersionMetadataUpdater(versionsService, this.issueReporter);
    this.propertiesFile = this.directory.resolve("gradle.properties");
    this.metadataOutput = this.directory.resolve("metadata-output.txt");
  }

  @Test
  void skipsWhenDisabledWithZeroLockfileFetches() throws IOException {
    givenProperties(VersionFixtures.staleProperties());
    var originalBytes = Files.readAllBytes(this.propertiesFile);
    var results = officialResults(passed("v1.42.0"));

    var outcome = this.updater.update(results, new UpdateOptions(false, this.propertiesFile, VersionFixtures.UV, false, true, this.metadataOutput));

    assertThat(outcome)
        .extracting(UpdateOutcome::status, UpdateOutcome::updateType, UpdateOutcome::updated, UpdateOutcome::exitCode)
        .containsExactly(MetadataStatus.SKIPPED, UpdateType.NONE, false, VersionMetadataExitCodes.OK);

    assertThat(this.propertiesFile)
        .hasBinaryContent(originalBytes);

    assertThat(Files.readString(this.metadataOutput))
        .contains("metadata-status=skipped\n")
        .contains("updated=false\n");

    verifyNoInteractions(this.repositoryClient, this.issueReporter);
  }

  @Test
  void skipsCustomImageAndCustomRegistryWithZeroLockfileFetches() throws IOException {
    givenProperties(VersionFixtures.staleProperties());
    var originalBytes = Files.readAllBytes(this.propertiesFile);

    var customImageResults = new TagsTestResults(OFFICIAL_REGISTRY, "custom/docling-serve", List.of(passed("v1.42.0")));
    var customRegistryResults = new TagsTestResults("quay.io", OFFICIAL_IMAGE, List.of(passed("v1.42.0")));

    assertThat(this.updater.update(customImageResults, options(true, false, true)).status())
        .isEqualTo(MetadataStatus.SKIPPED);

    assertThat(this.updater.update(customRegistryResults, options(true, false, true)).status())
        .isEqualTo(MetadataStatus.SKIPPED);

    assertThat(this.propertiesFile)
        .hasBinaryContent(originalBytes);

    verifyNoInteractions(this.repositoryClient, this.issueReporter);
  }

  @Test
  void bumpsTagAndUpdatesVersionsAtomicallyAndWritesMachineReadableOutput() throws IOException {
    givenProperties(VersionFixtures.expectedProperties());
    var lockfile142 = VersionFixtures.lockfile()
        .replace("version = \"0.9.5\"", "version = \"0.9.6\"");
    when(this.repositoryClient.fetchLockfile("v1.42.0")).thenReturn(lockfile142);

    var results = officialResults(passed("v1.41.0"), passed("v1.42.0"), failed("v1.43.0"), passed("v2.0.0"));

    var outcome = this.updater.update(results, options(true, false, true));

    assertThat(outcome)
        .extracting(
            UpdateOutcome::status, UpdateOutcome::currentTag, UpdateOutcome::selectedTag, UpdateOutcome::updateType, UpdateOutcome::updated, UpdateOutcome::dryRun, UpdateOutcome::newerFailedTags, UpdateOutcome::exitCode
        )
        .containsExactly(MetadataStatus.OK, "v1.41.0", "v1.42.0", UpdateType.BUMP, true, false, List.of("v1.43.0"), VersionMetadataExitCodes.OK);

    assertThat(Files.readString(this.propertiesFile, StandardCharsets.ISO_8859_1))
        .isEqualTo(
            VersionFixtures.expectedProperties()
                .replace("doclingServeTag=v1.41.0", "doclingServeTag=v1.42.0")
                .replace("wcwidthVersion=0.9.5", "wcwidthVersion=0.9.6")
        );

    assertThat(Files.readString(this.metadataOutput))
        .isEqualTo("""
            metadata-status=ok
            current-tag=v1.41.0
            selected-tag=v1.42.0
            update-type=bump
            updated=true
            dry-run=false
            newer-failed-tags=v1.43.0
            """);

    verify(this.repositoryClient, times(1)).fetchLockfile("v1.42.0");
    verifyNoInteractions(this.issueReporter);
  }

  @Test
  void restoresMissingPropertyOnUnchangedPin() throws IOException {
    givenProperties(VersionFixtures.expectedProperties().replace("wcwidthVersion=0.9.5\n", ""));
    when(this.repositoryClient.fetchLockfile("v1.41.0")).thenReturn(VersionFixtures.lockfile());

    var outcome = this.updater.update(officialResults(passed("v1.41.0")), options(true, false, true));

    assertThat(outcome)
        .extracting(UpdateOutcome::status, UpdateOutcome::currentTag, UpdateOutcome::selectedTag, UpdateOutcome::updateType, UpdateOutcome::updated, UpdateOutcome::exitCode)
        .containsExactly(MetadataStatus.OK, "v1.41.0", "v1.41.0", UpdateType.REFRESH, true, VersionMetadataExitCodes.OK);

    assertThat(Files.readString(this.propertiesFile, StandardCharsets.ISO_8859_1))
        .isEqualTo(VersionFixtures.expectedProperties());

    verify(this.repositoryClient, times(1)).fetchLockfile("v1.41.0");
  }

  @Test
  void restoresStalePropertiesOnUnchangedPinAndSecondRunIsNoOp() throws IOException {
    var staleTwo = VersionFixtures.expectedProperties()
        .replace("tabulateVersion=0.10.0", "tabulateVersion=0.9.0")
        .replace("wcwidthVersion=0.9.5", "wcwidthVersion=0.9.4");
    givenProperties(staleTwo);
    when(this.repositoryClient.fetchLockfile("v1.41.0")).thenReturn(VersionFixtures.lockfile());

    var first = this.updater.update(officialResults(passed("v1.41.0")), options(true, false, true));

    assertThat(first)
        .extracting(UpdateOutcome::status, UpdateOutcome::updateType, UpdateOutcome::updated)
        .containsExactly(MetadataStatus.OK, UpdateType.REFRESH, true);

    assertThat(Files.readString(this.propertiesFile, StandardCharsets.ISO_8859_1))
        .isEqualTo(VersionFixtures.expectedProperties());

    var bytesAfterFirst = Files.readAllBytes(this.propertiesFile);
    var mtimeAfterFirst = Files.getLastModifiedTime(this.propertiesFile);

    var secondOutput = this.directory.resolve("metadata-output-2.txt");
    var second = this.updater.update(officialResults(passed("v1.41.0")), new UpdateOptions(true, this.propertiesFile, VersionFixtures.UV, false, true, secondOutput));

    assertThat(second)
        .extracting(UpdateOutcome::status, UpdateOutcome::updateType, UpdateOutcome::updated, UpdateOutcome::exitCode)
        .containsExactly(MetadataStatus.OK, UpdateType.NONE, false, VersionMetadataExitCodes.OK);

    assertThat(this.propertiesFile)
        .hasBinaryContent(bytesAfterFirst);

    assertThat(Files.getLastModifiedTime(this.propertiesFile))
        .isEqualTo(mtimeAfterFirst);

    assertThat(Files.readString(secondOutput))
        .contains("update-type=none\n")
        .contains("updated=false\n");

    verify(this.repositoryClient, times(2)).fetchLockfile("v1.41.0");
  }

  @Test
  void dryRunReportsCandidateChangeWithoutWritingOrSignalingPrEligibility() throws IOException {
    givenProperties(VersionFixtures.expectedProperties());
    var originalBytes = Files.readAllBytes(this.propertiesFile);
    when(this.repositoryClient.fetchLockfile("v1.42.0")).thenReturn(VersionFixtures.lockfile());

    var outcome = this.updater.update(officialResults(passed("v1.42.0")), options(true, true, true));

    assertThat(outcome)
        .extracting(UpdateOutcome::status, UpdateOutcome::currentTag, UpdateOutcome::selectedTag, UpdateOutcome::updateType, UpdateOutcome::updated, UpdateOutcome::dryRun, UpdateOutcome::exitCode)
        .containsExactly(MetadataStatus.OK, "v1.41.0", "v1.42.0", UpdateType.BUMP, false, true, VersionMetadataExitCodes.OK);

    assertThat(this.propertiesFile)
        .hasBinaryContent(originalBytes);

    assertThat(Files.readString(this.metadataOutput))
        .contains("metadata-status=ok\n")
        .contains("update-type=bump\n")
        .contains("updated=false\n")
        .contains("dry-run=true\n");
  }

  @Test
  void holdsPinAndDoesNotFallBackWhenNewestPassingTagLookupFails() throws IOException {
    givenProperties(VersionFixtures.expectedProperties());
    var originalBytes = Files.readAllBytes(this.propertiesFile);
    var lockfileMissingWcwidth = VersionFixtures.lockfile().replace("name = \"wcwidth\"", "name = \"other-pkg\"");
    when(this.repositoryClient.fetchLockfile("v1.43.0")).thenReturn(lockfileMissingWcwidth);

    var results = officialResults(passed("v1.41.0"), passed("v1.42.0"), passed("v1.43.0"));
    var outcome = this.updater.update(results, options(true, false, true));

    assertThat(outcome)
        .extracting(UpdateOutcome::status, UpdateOutcome::currentTag, UpdateOutcome::selectedTag, UpdateOutcome::updateType, UpdateOutcome::updated, UpdateOutcome::exitCode)
        .containsExactly(MetadataStatus.LOOKUP_FAILED, "v1.41.0", "v1.43.0", UpdateType.NONE, false, VersionMetadataExitCodes.FAILED);

    assertThat(this.propertiesFile)
        .hasBinaryContent(originalBytes);

    verify(this.repositoryClient, times(1)).fetchLockfile("v1.43.0");
    verify(this.repositoryClient, never()).fetchLockfile("v1.42.0");
    verify(this.issueReporter, times(1)).reportCandidateFailure(eq("v1.43.0"), any(LockedPackageNotFoundException.class));
  }

  @Test
  void doesNotOpenIssueWhenCandidateLookupFailsAndIssueCreationIsDisabled() throws IOException {
    givenProperties(VersionFixtures.expectedProperties());
    var lockfileMissingWcwidth = VersionFixtures.lockfile().replace("name = \"wcwidth\"", "name = \"other-pkg\"");
    when(this.repositoryClient.fetchLockfile("v1.42.0")).thenReturn(lockfileMissingWcwidth);

    var outcome = this.updater.update(officialResults(passed("v1.42.0")), options(true, false, false));

    assertThat(outcome)
        .extracting(UpdateOutcome::status, UpdateOutcome::exitCode)
        .containsExactly(MetadataStatus.LOOKUP_FAILED, VersionMetadataExitCodes.FAILED);

    verifyNoInteractions(this.issueReporter);
  }

  @Test
  void doesNotOpenIssueForCurrentTagLookupFailure() throws IOException {
    givenProperties(VersionFixtures.expectedProperties());
    var originalBytes = Files.readAllBytes(this.propertiesFile);
    var lockfileMissingWcwidth = VersionFixtures.lockfile().replace("name = \"wcwidth\"", "name = \"other-pkg\"");
    when(this.repositoryClient.fetchLockfile("v1.41.0")).thenReturn(lockfileMissingWcwidth);

    var outcome = this.updater.update(officialResults(passed("v1.41.0")), options(true, false, true));

    assertThat(outcome)
        .extracting(UpdateOutcome::status, UpdateOutcome::currentTag, UpdateOutcome::selectedTag, UpdateOutcome::exitCode)
        .containsExactly(MetadataStatus.LOOKUP_FAILED, "v1.41.0", "v1.41.0", VersionMetadataExitCodes.FAILED);

    assertThat(this.propertiesFile)
        .hasBinaryContent(originalBytes);

    verifyNoInteractions(this.issueReporter);
  }

  @Test
  void doesNotOpenIssueForTransientLockfileFailureAndExitsWithUnavailableCode() throws IOException {
    givenProperties(VersionFixtures.expectedProperties());
    var originalBytes = Files.readAllBytes(this.propertiesFile);
    when(this.repositoryClient.fetchLockfile("v1.42.0")).thenThrow(new RepositoryFileUnavailableException("v1.42.0", "uv.lock", "HTTP 503", null));

    var outcome = this.updater.update(officialResults(passed("v1.42.0")), options(true, false, true));

    assertThat(outcome)
        .extracting(UpdateOutcome::status, UpdateOutcome::currentTag, UpdateOutcome::selectedTag, UpdateOutcome::updated, UpdateOutcome::exitCode)
        .containsExactly(MetadataStatus.LOOKUP_TRANSIENT, "v1.41.0", "v1.42.0", false, VersionMetadataExitCodes.UNAVAILABLE);

    assertThat(this.propertiesFile)
        .hasBinaryContent(originalBytes);

    assertThat(Files.readString(this.metadataOutput))
        .contains("metadata-status=lookup-transient\n")
        .contains("updated=false\n");

    verifyNoInteractions(this.issueReporter);
  }

  @Test
  void stillWritesOutputsWhenIssueReportingFailsWithARuntimeException() throws IOException {
    givenProperties(VersionFixtures.expectedProperties());
    var lockfileMissingWcwidth = VersionFixtures.lockfile().replace("name = \"wcwidth\"", "name = \"other-pkg\"");
    when(this.repositoryClient.fetchLockfile("v1.42.0")).thenReturn(lockfileMissingWcwidth);
    doThrow(new GHException("paging failed")).when(this.issueReporter).reportCandidateFailure(eq("v1.42.0"), any());

    var outcome = this.updater.update(officialResults(passed("v1.42.0")), options(true, false, true));

    assertThat(outcome)
        .extracting(UpdateOutcome::status, UpdateOutcome::exitCode)
        .containsExactly(MetadataStatus.LOOKUP_FAILED, VersionMetadataExitCodes.FAILED);

    assertThat(Files.readString(this.metadataOutput))
        .contains("metadata-status=lookup-failed\n")
        .contains("updated=false\n");
  }

  @Test
  void neverReportsABumpWhenTheTagLineCannotBeRewritten() throws IOException {
    var original = VersionFixtures.expectedProperties().replace("doclingServeTag=v1.41.0", "doclingServeTag v1.41.0");
    givenProperties(original);

    var outcome = this.updater.update(officialResults(passed("v1.42.0")), options(true, false, true));

    assertThat(outcome)
        .extracting(UpdateOutcome::status, UpdateOutcome::updateType, UpdateOutcome::updated, UpdateOutcome::exitCode)
        .containsExactly(MetadataStatus.LOOKUP_FAILED, UpdateType.NONE, false, VersionMetadataExitCodes.FAILED);

    assertThat(Files.readString(this.propertiesFile, StandardCharsets.ISO_8859_1))
        .isEqualTo(original);

    verifyNoInteractions(this.repositoryClient, this.issueReporter);
  }

  @Test
  void failsWhenTheUvVersionIsOmittedForEnabledRun() throws IOException {
    var original = VersionFixtures.expectedProperties();
    givenProperties(original);

    var outcome = this.updater.update(officialResults(passed("v1.42.0")), new UpdateOptions(true, this.propertiesFile, null, false, true, this.metadataOutput));

    assertThat(outcome)
        .extracting(UpdateOutcome::status, UpdateOutcome::exitCode)
        .containsExactly(MetadataStatus.LOOKUP_FAILED, VersionMetadataExitCodes.FAILED);

    assertThat(Files.readString(this.propertiesFile, StandardCharsets.ISO_8859_1))
        .isEqualTo(original);

    verifyNoInteractions(this.repositoryClient, this.issueReporter);
  }

  @Test
  void failsWhenPropertiesFileIsOmittedForEnabledRun() throws IOException {
    var outcome = this.updater.update(officialResults(passed("v1.42.0")), new UpdateOptions(true, null, VersionFixtures.UV, false, true, this.metadataOutput));

    assertThat(outcome)
        .extracting(UpdateOutcome::status, UpdateOutcome::exitCode)
        .containsExactly(MetadataStatus.LOOKUP_FAILED, VersionMetadataExitCodes.FAILED);

    verifyNoInteractions(this.repositoryClient, this.issueReporter);
  }

  private void givenProperties(String content) throws IOException {
    Files.writeString(this.propertiesFile, content, StandardCharsets.ISO_8859_1);
  }

  private UpdateOptions options(boolean updateDefaultImage, boolean dryRun, boolean createGithubIssue) {
    return new UpdateOptions(updateDefaultImage, this.propertiesFile, VersionFixtures.UV, dryRun, createGithubIssue, this.metadataOutput);
  }

  private static TagsTestResults officialResults(TagTestResult... entries) {
    return new TagsTestResults(OFFICIAL_REGISTRY, OFFICIAL_IMAGE, List.of(entries));
  }

  private static TagTestResult passed(String tag) {
    return TagTestResult.builder()
        .tag(tag)
        .result(Result.success("Passed"))
        .build();
  }

  private static TagTestResult failed(String tag) {
    return TagTestResult.builder()
        .tag(tag)
        .result(Result.failure("Failed", new RuntimeException("boom")))
        .build();
  }
}
