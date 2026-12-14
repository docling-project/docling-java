package ai.docling.client.tester.parity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kohsuke.github.GHIssue;
import org.kohsuke.github.GHIssueBuilder;
import org.kohsuke.github.GHIssueComment;
import org.kohsuke.github.GHIssueCommentQueryBuilder;
import org.kohsuke.github.GHIssueQueryBuilder;
import org.kohsuke.github.GHIssueState;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.PagedIterable;
import org.kohsuke.github.PagedIterator;
import org.mockito.ArgumentCaptor;

import ai.docling.client.tester.config.Config;
import ai.docling.client.tester.parity.domain.DifferenceCategory;
import ai.docling.client.tester.parity.domain.ModelDifference;
import ai.docling.client.tester.parity.domain.ModelParityReport;

class ModelParityIssueReporterTests {
  private static final ModelDifference MISSING = new ModelDifference(DifferenceCategory.MISSING_PROPERTY, "TableCell", "fillable", "`boolean`", "-");
  private static final ModelDifference NULLABLE = new ModelDifference(DifferenceCategory.REQUIRED, "TableCell", "bbox", "may be null", "non-null");
  private static final ModelDifference NOTE = new ModelDifference(DifferenceCategory.LOOSE_TYPE, "BoundingBox", "coord_origin", "`CoordOrigin`", "`String`");

  GHRepository repo;
  ModelParityIssueReporter reporter;

  @BeforeEach
  void setUp() {
    this.repo = mock(GHRepository.class);
    this.reporter = new ModelParityIssueReporter(mock(Config.class)) {
      @Override
      protected GHRepository openRepository() {
        return repo;
      }
    };
  }

  @Test
  void opensAnIssueWithTheMarkerWhenThereAreFindingsAndNoneIsOpen() throws IOException {
    givenOpenIssues();
    var builder = mockIssueBuilder();

    this.reporter.report(report("2.108.0", MISSING, NOTE));

    verify(this.repo).createIssue("[Docling Core Model Parity] Comparison with docling-core 2.108.0");
    verify(builder).label("automation");
    verify(builder).label("module:docling-core");

    var body = ArgumentCaptor.forClass(String.class);
    verify(builder).body(body.capture());
    assertThat(body.getValue())
        .contains("1 drift finding, 1 note against docling-core 2.108.0")
        .contains("| `TableCell` | `fillable` | `boolean` | - |")
        .contains(":docling-version-tests:reportDoclingModelParity")
        .contains(":docling-version-tests:checkDoclingModelParity")
        .contains(ModelParityIssueReporter.BODY_MARKER);
    verify(builder).create();
  }

  @Test
  void opensAnIssueForNotesAlone() throws IOException {
    givenOpenIssues();
    var builder = mockIssueBuilder();

    this.reporter.report(report("2.108.0", NOTE));

    var body = ArgumentCaptor.forClass(String.class);
    verify(builder).body(body.capture());
    assertThat(body.getValue()).contains("0 drift findings, 1 note against docling-core 2.108.0");
    verify(builder).create();
  }

  @Test
  void updatesTheDescriptionInPlaceWithoutCommenting() throws IOException {
    var existing = givenExistingIssue(report("2.107.0", MISSING));

    this.reporter.report(report("2.108.0", MISSING, NULLABLE));

    verify(existing, never()).setTitle(anyString());
    verify(existing).setBody(ModelParityIssueReporter.formatBody(report("2.108.0", MISSING, NULLABLE)));
    verify(existing, never()).comment(anyString());
    verify(existing, never()).close();
    verify(this.repo, never()).createIssue(anyString());
  }

  @Test
  void leavesACurrentIssueAlone() throws IOException {
    var existing = givenExistingIssue(report("2.108.0", MISSING));

    this.reporter.report(report("2.108.0", MISSING));

    verify(existing, never()).setTitle(anyString());
    verify(existing, never()).setBody(anyString());
    verify(existing, never()).comment(anyString());
  }

  @Test
  void refreshesTheBodyAndKeepsTheIssueOpenWhenOnlyNotesRemain() throws IOException {
    var existing = givenExistingIssue(report("2.107.0", MISSING, NOTE));

    this.reporter.report(report("2.108.0", NOTE));

    verify(existing).setBody(ModelParityIssueReporter.formatBody(report("2.108.0", NOTE)));
    verify(existing, never()).comment(anyString());
    verify(existing, never()).close();
  }

  @Test
  void commentsWithTheCheckedVersionAndThenClosesOnAnEmptyReport() throws IOException {
    var existing = givenExistingIssue(report("2.107.0", NOTE));
    givenComments(existing);

    this.reporter.report(report("2.108.0"));

    var order = inOrder(existing);
    order.verify(existing).comment("Checked docling-core 2.108.0: no drift findings and no notes. Closing this issue.");
    order.verify(existing).close();
    // The last report stays in the description.
    verify(existing, never()).setBody(anyString());
  }

  @Test
  void doesNotCommentTwiceWhenClosingFailedAfterTheComment() throws IOException {
    var existing = givenExistingIssue(report("2.107.0", NOTE));
    var comments = givenComments(existing);
    when(existing.comment(anyString())).thenAnswer(invocation -> {
      var comment = mock(GHIssueComment.class);
      when(comment.getBody()).thenReturn(invocation.getArgument(0));
      comments.add(comment);

      return comment;
    });
    doThrow(new IOException("Server error")).doNothing().when(existing).close();

    assertThatIOException().isThrownBy(() -> this.reporter.report(report("2.108.0")));
    this.reporter.report(report("2.108.0"));

    verify(existing, times(1)).comment(anyString());
    verify(existing, times(2)).close();
  }

  @Test
  void doesNothingOnAnEmptyReportWhenNoIssueIsOpen() throws IOException {
    givenOpenIssues();

    this.reporter.report(report("2.108.0"));

    verify(this.repo, never()).createIssue(anyString());
  }

  @Test
  void findsARenamedTrackerByItsMarkerAndKeepsItsCustomTitle() throws IOException {
    var existing = givenExistingIssue(report("2.107.0", MISSING));
    when(existing.getTitle()).thenReturn("Java model parity (renamed by a maintainer)");

    this.reporter.report(report("2.108.0", MISSING, NULLABLE));

    verify(existing, never()).setTitle(anyString());
    verify(existing).setBody(ModelParityIssueReporter.formatBody(report("2.108.0", MISSING, NULLABLE)));
    verify(this.repo, never()).createIssue(anyString());
  }

  @Test
  void ignoresAPullRequestAndAnIssueWithTheSamePrefixButNoMarker() throws IOException {
    var pullRequest = mock(GHIssue.class);
    when(pullRequest.isPullRequest()).thenReturn(true);
    when(pullRequest.getTitle()).thenReturn("[Docling Core Model Parity] Comparison with docling-core 2.108.0");
    when(pullRequest.getBody()).thenReturn(ModelParityIssueReporter.formatBody(report("2.108.0", MISSING)));
    var other = mock(GHIssue.class);
    when(other.getTitle()).thenReturn("[Docling Core Model Parity] Discuss the metadata changes");
    when(other.getBody()).thenReturn("Let's talk about backward compatibility.");
    givenOpenIssues(pullRequest, other);
    var builder = mockIssueBuilder();

    this.reporter.report(report("2.108.0", MISSING));

    verify(pullRequest, never()).setBody(anyString());
    verify(pullRequest, never()).setTitle(anyString());
    verify(other, never()).setBody(anyString());
    verify(other, never()).setTitle(anyString());
    verify(builder).create();
  }

  @Test
  void cutsABodyThatIsTooLongForGitHub() {
    var differences = IntStream.range(0, 2_000)
        .mapToObj(index -> new ModelDifference(DifferenceCategory.MISSING_PROPERTY, "Type" + index, "fillable", "`boolean`", "-"))
        .toList();
    var report = new ModelParityReport("2.108.0", "1.12.0", "ai.docling.core.DoclingDocument", differences);

    var body = ModelParityIssueReporter.formatBody(report);

    assertThat(report.toMarkdown()).hasSizeGreaterThan(ModelParityIssueReporter.MAX_BODY_LENGTH);
    assertThat(body)
        .hasSizeLessThanOrEqualTo(ModelParityIssueReporter.MAX_BODY_LENGTH)
        .contains("The report is too long for an issue and was cut")
        .contains(ModelParityIssueReporter.BODY_MARKER);
  }

  private static ModelParityReport report(String version, ModelDifference... differences) {
    return new ModelParityReport(version, "1.12.0", "ai.docling.core.DoclingDocument", List.of(differences));
  }

  private GHIssue givenExistingIssue(ModelParityReport previous) throws IOException {
    var existing = mock(GHIssue.class);
    when(existing.getTitle()).thenReturn(ModelParityIssueReporter.formatTitle(previous));
    when(existing.getBody()).thenReturn(ModelParityIssueReporter.formatBody(previous));
    when(existing.getHtmlUrl()).thenReturn(URI.create("https://github.com/docling-project/docling-java/issues/999").toURL());
    givenOpenIssues(existing);

    return existing;
  }

  @SuppressWarnings("unchecked")
  private static List<GHIssueComment> givenComments(GHIssue issue) {
    var comments = new ArrayList<GHIssueComment>();
    var query = mock(GHIssueCommentQueryBuilder.class);
    var iterable = (PagedIterable<GHIssueComment>) mock(PagedIterable.class);

    when(issue.queryComments()).thenReturn(query);
    when(query.list()).thenReturn(iterable);
    when(iterable.iterator()).thenAnswer(invocation -> pagedIterator(List.copyOf(comments)));

    return comments;
  }

  @SuppressWarnings("unchecked")
  private static <T> PagedIterator<T> pagedIterator(List<T> items) {
    var iterator = (PagedIterator<T>) mock(PagedIterator.class);
    var list = items.iterator();
    when(iterator.hasNext()).thenAnswer(invocation -> list.hasNext());
    when(iterator.next()).thenAnswer(invocation -> list.next());

    return iterator;
  }

  @SuppressWarnings("unchecked")
  private void givenOpenIssues(GHIssue... issues) {
    var queryBuilder = mock(GHIssueQueryBuilder.ForRepository.class);
    var iterable = (PagedIterable<GHIssue>) mock(PagedIterable.class);

    when(this.repo.queryIssues()).thenReturn(queryBuilder);
    when(queryBuilder.state(GHIssueState.OPEN)).thenReturn(queryBuilder);
    when(queryBuilder.label("automation")).thenReturn(queryBuilder);
    when(queryBuilder.label("module:docling-core")).thenReturn(queryBuilder);
    when(queryBuilder.list()).thenReturn(iterable);
    when(iterable.iterator()).thenAnswer(invocation -> pagedIterator(List.of(issues)));
  }

  private GHIssueBuilder mockIssueBuilder() throws IOException {
    var builder = mock(GHIssueBuilder.class);
    var created = mock(GHIssue.class);

    when(this.repo.createIssue(anyString())).thenReturn(builder);
    when(builder.label(anyString())).thenReturn(builder);
    when(builder.body(anyString())).thenReturn(builder);
    when(builder.create()).thenReturn(created);
    when(created.getHtmlUrl()).thenReturn(URI.create("https://github.com/docling-project/docling-java/issues/1000").toURL());

    return builder;
  }
}
