package ai.docling.client.tester.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.stream.IntStream;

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
import ai.docling.client.tester.model.domain.DifferenceCategory;
import ai.docling.client.tester.model.domain.ModelDifference;
import ai.docling.client.tester.model.domain.ModelParityReport;

class ModelParityIssueReporterTests {
  private static final ModelDifference MISSING = new ModelDifference(DifferenceCategory.MISSING_PROPERTY, "TableCell", "fillable", "boolean", "-");
  private static final ModelDifference NULLABLE = new ModelDifference(DifferenceCategory.REQUIRED, "TableCell", "bbox", "may be null", "non-null");
  private static final ModelDifference NOTE = new ModelDifference(DifferenceCategory.LOOSE_TYPE, "BoundingBox", "coord_origin", "CoordOrigin", "String");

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
  void opensAnIssueWhenTheModelDriftsAndNoneIsOpen() throws IOException {
    givenOpenAutomationIssues();
    var builder = mockIssueBuilder();

    this.reporter.report(report("2.108.0", MISSING, NOTE));

    verify(this.repo).createIssue("[Docling Core Model Parity] Java model lags behind docling-core 2.108.0");
    verify(builder).label("automation");
    verify(builder).label("module:docling-core");

    var body = ArgumentCaptor.forClass(String.class);
    verify(builder).body(body.capture());
    assertThat(body.getValue())
        .contains("1 difference between the Java model and docling-core 2.108.0")
        .contains("| `TableCell` | `fillable` | boolean | - |")
        .contains(":docling-version-tests:checkDoclingModelParity")
        .contains("<!-- docling-model-parity-fingerprint: %s -->".formatted(report("2.108.0", MISSING).fingerprint()));
    verify(builder).create();
  }

  @Test
  void updatesTheOpenIssueAndCommentsWhenTheDifferencesChange() throws IOException {
    var existing = givenExistingIssue(report("2.107.0", MISSING));

    this.reporter.report(report("2.108.0", MISSING, NULLABLE));

    verify(existing).setTitle("[Docling Core Model Parity] Java model lags behind docling-core 2.108.0");
    verify(existing).setBody(ModelParityIssueReporter.formatBody(report("2.108.0", MISSING, NULLABLE)));

    var comment = ArgumentCaptor.forClass(String.class);
    verify(existing).comment(comment.capture());
    assertThat(comment.getValue()).contains("2 differences between the Java model and docling-core 2.108.0");
    verify(this.repo, never()).createIssue(anyString());
  }

  @Test
  void updatesTheDescriptionWithoutCommentingWhenOnlyTheVersionChanges() throws IOException {
    var existing = givenExistingIssue(report("2.107.0", MISSING));

    this.reporter.report(report("2.108.0", MISSING, NOTE));

    verify(existing).setTitle("[Docling Core Model Parity] Java model lags behind docling-core 2.108.0");
    verify(existing).setBody(anyString());
    verify(existing, never()).comment(anyString());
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
  void closesTheOpenIssueOnceOnlyNotesRemain() throws IOException {
    var existing = givenExistingIssue(report("2.107.0", MISSING));

    this.reporter.report(report("2.108.0", NOTE));

    var comment = ArgumentCaptor.forClass(String.class);
    verify(existing).comment(comment.capture());
    assertThat(comment.getValue()).isEqualTo("The Java model is in sync with docling-core 2.108.0. Closing this issue.");
    verify(existing).close();
  }

  @Test
  void doesNothingWhenInSyncAndNoIssueIsOpen() throws IOException {
    givenOpenAutomationIssues();

    this.reporter.report(report("2.108.0"));

    verify(this.repo, never()).createIssue(anyString());
  }

  @Test
  void ignoresOtherAutomationIssues() throws IOException {
    var other = mock(GHIssue.class);
    when(other.getTitle()).thenReturn("[Docling Serve Version Metadata] Failed to resolve package versions for v1.42.0");
    givenOpenAutomationIssues(other);
    var builder = mockIssueBuilder();

    this.reporter.report(report("2.108.0", MISSING));

    verify(other, never()).comment(anyString());
    verify(other, never()).setBody(anyString());
    verify(builder).create();
  }

  @Test
  void cutsABodyThatIsTooLongForGitHub() {
    var differences = IntStream.range(0, 2_000)
        .mapToObj(index -> new ModelDifference(DifferenceCategory.MISSING_PROPERTY, "Type" + index, "fillable", "boolean", "-"))
        .toList();
    var report = new ModelParityReport("2.108.0", "1.12.0", "ai.docling.core.DoclingDocument", differences);

    var body = ModelParityIssueReporter.formatBody(report);

    assertThat(report.toMarkdown()).hasSizeGreaterThan(ModelParityIssueReporter.MAX_BODY_LENGTH);
    assertThat(body)
        .hasSizeLessThanOrEqualTo(ModelParityIssueReporter.MAX_BODY_LENGTH)
        .contains("The report is too long for an issue and was cut")
        .contains("<!-- docling-model-parity-fingerprint: %s -->".formatted(report.fingerprint()));
    assertThat(ModelParityIssueReporter.fingerprintOf(body)).isEqualTo(report.fingerprint());
  }

  private static ModelParityReport report(String version, ModelDifference... differences) {
    return new ModelParityReport(version, "1.12.0", "ai.docling.core.DoclingDocument", List.of(differences));
  }

  private GHIssue givenExistingIssue(ModelParityReport previous) throws IOException {
    var existing = mock(GHIssue.class);
    when(existing.getTitle()).thenReturn(ModelParityIssueReporter.formatTitle(previous));
    when(existing.getBody()).thenReturn(ModelParityIssueReporter.formatBody(previous));
    when(existing.getHtmlUrl()).thenReturn(URI.create("https://github.com/docling-project/docling-java/issues/999").toURL());
    givenOpenAutomationIssues(existing);

    return existing;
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

    when(this.repo.createIssue(anyString())).thenReturn(builder);
    when(builder.label(anyString())).thenReturn(builder);
    when(builder.body(anyString())).thenReturn(builder);
    when(builder.create()).thenReturn(created);
    when(created.getHtmlUrl()).thenReturn(URI.create("https://github.com/docling-project/docling-java/issues/1000").toURL());

    return builder;
  }
}
