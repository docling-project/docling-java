package ai.docling.client.tester.versions.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.URI;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kohsuke.github.GHIssue;
import org.kohsuke.github.GHIssueBuilder;
import org.kohsuke.github.GHIssueQueryBuilder;
import org.kohsuke.github.GHIssueState;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.PagedIterable;
import org.kohsuke.github.PagedIterator;
import org.mockito.ArgumentCaptor;

import ai.docling.client.tester.config.Config;
import ai.docling.client.tester.versions.client.RepositoryFileRejectedException;
import ai.docling.client.tester.versions.domain.AmbiguousLockedVersionException;
import ai.docling.client.tester.versions.domain.LockedPackageNotFoundException;
import ai.docling.client.tester.versions.domain.MalformedLockfileException;

class VersionMetadataIssueReporterTests {
  GHRepository repo;
  VersionMetadataIssueReporter reporter;

  @BeforeEach
  void setUp() {
    this.repo = mock(GHRepository.class);
    var config = mock(Config.class);
    this.reporter = new VersionMetadataIssueReporter(config) {
      @Override
      protected GHRepository openRepository() {
        return repo;
      }
    };
  }

  @Test
  void opensNewIssueWhenNoneExistsForCandidateTag() throws IOException {
    givenOpenAutomationIssues();
    var builder = mockIssueBuilder();

    this.reporter.reportCandidateFailure("v1.42.0", new LockedPackageNotFoundException("wcwidth", "v1.42.0"));

    verify(this.repo).createIssue("[Docling Serve Version Metadata] Failed to resolve package versions for v1.42.0");
    verify(builder).label("automation");
    verify(builder).label("area:docling-serve");

    var bodyCaptor = ArgumentCaptor.forClass(String.class);
    verify(builder).body(bodyCaptor.capture());
    assertThat(bodyCaptor.getValue())
        .contains("v1.42.0")
        .contains("wcwidth")
        .contains("missing from `uv.lock`");
    verify(builder).create();
  }

  @Test
  void commentsOnExistingOpenIssueForSameCandidateTagInsteadOfOpeningDuplicate() throws IOException {
    var existing = mock(GHIssue.class);
    when(existing.getTitle()).thenReturn("[Docling Serve Version Metadata] Failed to resolve package versions for v1.42.0");
    when(existing.getHtmlUrl()).thenReturn(URI.create("https://github.com/docling-project/docling-java/issues/999").toURL());
    givenOpenAutomationIssues(existing);

    this.reporter.reportCandidateFailure("v1.42.0", new AmbiguousLockedVersionException("accelerate", "v1.42.0", List.of("1.15.0", "1.16.0")));

    var commentCaptor = ArgumentCaptor.forClass(String.class);
    verify(existing).comment(commentCaptor.capture());
    assertThat(commentCaptor.getValue())
        .contains("v1.42.0")
        .contains("accelerate")
        .contains("1.15.0, 1.16.0");
    verify(this.repo, never()).createIssue(anyString());
  }

  @Test
  void ignoresUnrelatedOpenIssuesAndTagPrefixCollisions() throws IOException {
    var compatibilityIssue = mock(GHIssue.class);
    when(compatibilityIssue.getTitle()).thenReturn("[Docling Serve Testing] - Error testing version(s) against Docling Serve");

    var otherTagIssue = mock(GHIssue.class);
    when(otherTagIssue.getTitle()).thenReturn("[Docling Serve Version Metadata] Failed to resolve package versions for v1.4.01");

    givenOpenAutomationIssues(compatibilityIssue, otherTagIssue);
    var builder = mockIssueBuilder();

    this.reporter.reportCandidateFailure("v1.4.0", new MalformedLockfileException("v1.4.0", "syntax error"));

    verify(compatibilityIssue, never()).comment(anyString());
    verify(otherTagIssue, never()).comment(anyString());
    verify(this.repo).createIssue("[Docling Serve Version Metadata] Failed to resolve package versions for v1.4.0");
    verify(builder).create();
  }

  @Test
  void formatsBodiesForAllFailureTypes() {
    assertThat(VersionMetadataIssueReporter.formatBody("v1.42.0", new LockedPackageNotFoundException("wcwidth", "v1.42.0")))
        .contains("v1.42.0")
        .contains("wcwidth")
        .contains("missing from `uv.lock`");

    assertThat(VersionMetadataIssueReporter.formatBody("v1.42.0", new AmbiguousLockedVersionException("accelerate", "v1.42.0", List.of("1.15.0", "1.16.0"))))
        .contains("v1.42.0")
        .contains("accelerate")
        .contains("1.15.0, 1.16.0")
        .contains("environment markers");

    assertThat(VersionMetadataIssueReporter.formatBody("v1.42.0", new MalformedLockfileException("v1.42.0", "unexpected EOF")))
        .contains("v1.42.0")
        .contains("Malformed `uv.lock`")
        .contains("unexpected EOF");

    assertThat(VersionMetadataIssueReporter.formatBody("v1.42.0", new RepositoryFileRejectedException("v1.42.0", "uv.lock", 404)))
        .contains("v1.42.0")
        .contains("HTTP 404");
  }

  @SuppressWarnings("unchecked")
  private void givenOpenAutomationIssues(GHIssue... issues) {
    var queryBuilder = mock(GHIssueQueryBuilder.ForRepository.class);
    var iterable = (PagedIterable<GHIssue>) mock(PagedIterable.class);
    var iterator = (PagedIterator<GHIssue>) mock(PagedIterator.class);
    var list = List.of(issues).iterator();

    when(this.repo.queryIssues()).thenReturn(queryBuilder);
    when(queryBuilder.state(GHIssueState.OPEN)).thenReturn(queryBuilder);
    when(queryBuilder.label("automation")).thenReturn(queryBuilder);
    when(queryBuilder.list()).thenReturn(iterable);
    when(iterable.iterator()).thenReturn(iterator);
    when(iterator.hasNext()).thenAnswer(invocation -> list.hasNext());
    when(iterator.next()).thenAnswer(invocation -> list.next());
  }

  private GHIssueBuilder mockIssueBuilder() throws IOException {
    var builder = mock(GHIssueBuilder.class);
    var created = mock(GHIssue.class);
    when(created.getHtmlUrl()).thenReturn(URI.create("https://github.com/docling-project/docling-java/issues/1000").toURL());
    when(this.repo.createIssue(anyString())).thenReturn(builder);
    when(builder.label(anyString())).thenReturn(builder);
    when(builder.body(anyString())).thenReturn(builder);
    when(builder.create()).thenReturn(created);

    return builder;
  }
}
