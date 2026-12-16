package ai.docling.client.tester.parity.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.kohsuke.github.GHException;
import org.kohsuke.github.GHIssue;
import org.kohsuke.github.GHIssueQueryBuilder;
import org.kohsuke.github.GHIssueState;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.PagedIterable;
import org.kohsuke.github.PagedIterator;
import org.mockito.ArgumentCaptor;

import ai.docling.client.tester.config.Config;
import ai.docling.client.tester.parity.domain.DifferenceCategory;
import ai.docling.client.tester.parity.domain.ModelDifference;
import ai.docling.client.tester.parity.domain.ModelParityExitCodes;
import ai.docling.client.tester.parity.domain.ModelParityReport;
import ai.docling.client.tester.parity.service.ModelParityChecker;
import ai.docling.client.tester.parity.service.ModelParityIssueReporter;
import ai.docling.client.tester.parity.service.ModelParityResults;
import ai.docling.core.DoclingDocument;

class ModelParityCommandTests {
  private static final ModelDifference DRIFT = new ModelDifference(DifferenceCategory.MISSING_PROPERTY, "TableCell", "fillable", "`boolean`", "-");
  private static final ModelDifference NOTE = new ModelDifference(DifferenceCategory.NULL_AS_EMPTY, "Doc", "groups", "may be null", "`@JsonSetter(nulls = Nulls.AS_EMPTY)`");

  private final ModelParityResults results = new ModelParityResults(JsonMapper.builder().build());

  @TempDir
  Path directory;

  @Test
  void comparesOnceAndPublishesTheSameReportWithoutTheSchema() throws IOException {
    var report = report(DRIFT, NOTE);
    var checker = checkerReturning(report);
    var metadata = this.directory.resolve("github-output");

    var exitCode = compare(checker, metadata).call();

    assertThat(exitCode).isEqualTo(ModelParityExitCodes.OK);
    verify(checker, times(1)).check(any(Path.class), eq(DoclingDocument.class), eq("2.108.0"));
    assertThat(metadataOf(metadata)).containsExactlyInAnyOrderEntriesOf(Map.of(
        "report-path", this.directory.resolve("model-parity.md").toAbsolutePath().toString(), "result-path", this.directory.resolve("model-parity.json").toAbsolutePath()
            .toString(), "drift-count", "1", "note-count", "1", "has-findings", "true"));

    var reporter = mock(ModelParityIssueReporter.class);
    assertThat(publish(reporter).call()).isEqualTo(ModelParityExitCodes.OK);

    var published = ArgumentCaptor.forClass(ModelParityReport.class);
    verify(reporter).report(published.capture());
    assertThat(published.getValue()).isEqualTo(report);
    assertThat(published.getValue().toMarkdown()).isEqualTo(Files.readString(this.directory.resolve("model-parity.md")));
  }

  @Test
  void reportsFindingsForNotesAloneWithoutFailingTheStrictCheck() throws IOException {
    var metadata = this.directory.resolve("github-output");
    var command = compare(checkerReturning(report(NOTE)), metadata);
    command.reportOnly = false;

    assertThat(command.call()).isEqualTo(ModelParityExitCodes.OK);
    assertThat(metadataOf(metadata))
        .containsEntry("drift-count", "0")
        .containsEntry("note-count", "1")
        .containsEntry("has-findings", "true");
  }

  @Test
  void publishesACleanReportSoTheIssueCanBeClosed() throws IOException {
    var metadata = this.directory.resolve("github-output");
    compare(checkerReturning(report()), metadata).call();
    var reporter = mock(ModelParityIssueReporter.class);

    assertThat(metadataOf(metadata)).containsEntry("has-findings", "false");
    assertThat(publish(reporter).call()).isEqualTo(ModelParityExitCodes.OK);
    verify(reporter).report(report());
  }

  @Test
  void needsBothOutputFilesForTheMetadata() {
    var checker = mock(ModelParityChecker.class);
    var command = compare(checker, this.directory.resolve("github-output"));
    command.resultOutput = null;

    assertThat(command.call()).isEqualTo(ModelParityExitCodes.FAILED);
    verifyNoInteractions(checker);
  }

  @Test
  void skipsPublicationWhenTheResultIsMissing() {
    var reporter = mock(ModelParityIssueReporter.class);

    assertThat(publish(reporter).call())
        .isEqualTo(ModelParityExitCodes.FAILED);
    verifyNoInteractions(reporter);
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("invalidResults")
  void rejectsInvalidResultsBeforePublication(String scenario, String content) throws IOException {
    var reporter = mock(ModelParityIssueReporter.class);
    Files.writeString(this.directory.resolve("model-parity.json"), content);

    assertThat(publish(reporter).call())
        .as(scenario)
        .isEqualTo(ModelParityExitCodes.FAILED);
    verifyNoInteractions(reporter);
  }

  private static Stream<Arguments> invalidResults() {
    var valid = """
        {"doclingCoreVersion":"2.108.0","schemaVersion":null,"javaModel":"ai.docling.core.DoclingDocument",
         "driftCount":0,"noteCount":0,"differences":[]}
        """;
    var differences = "\"differences\":[]";
    var conflicting = """
        "differences":[{"category":"MISSING_TYPE","type":"A","schema":"object","java":"-"}],"differences":[]
        """;
    var unknown = """
        "differences":[{"category":"SOMETHING_NEW","type":"Doc","property":null,"schema":"-","java":"-"}]
        """;

    // @formatter:off
    return Stream.of(
        Arguments.of("empty file", ""),
        Arguments.of("truncated JSON", "{"),
        Arguments.of("array root", "[]"),
        Arguments.of("trailing object", valid.repeat(2)),
        Arguments.of("missing differences", valid.replace(",\"differences\":[]", "")),
        Arguments.of("invalid differences", valid.replace(differences, "\"differences\":{}")),
        Arguments.of("duplicate differences", valid.replace(differences, conflicting)),
        Arguments.of("incorrect count", valid.replace("\"driftCount\":0", "\"driftCount\":1")),
        Arguments.of("oversized count", valid.replace("\"noteCount\":0", "\"noteCount\":4294967296")),
        Arguments.of("missing model", valid.replace("\"javaModel\":\"ai.docling.core.DoclingDocument\",", "")),
        Arguments.of("different model", valid.replace("DoclingDocument", "Other")),
        Arguments.of("unknown category", valid.replace(differences, unknown)));
    // @formatter:on
  }

  @Test
  @SuppressWarnings("unchecked")
  void failsWhenPagingThroughIssuesThrows() throws IOException {
    var repo = mock(GHRepository.class);
    var query = mock(GHIssueQueryBuilder.ForRepository.class);
    var iterable = (PagedIterable<GHIssue>) mock(PagedIterable.class);
    var iterator = (PagedIterator<GHIssue>) mock(PagedIterator.class);
    when(repo.queryIssues()).thenReturn(query);
    when(query.state(GHIssueState.OPEN)).thenReturn(query);
    when(query.label("automation")).thenReturn(query);
    when(query.label("module:docling-core")).thenReturn(query);
    when(query.list()).thenReturn(iterable);
    when(iterable.iterator()).thenReturn(iterator);
    when(iterator.hasNext()).thenThrow(new GHException("Failed to retrieve issues", new IOException("Connection reset")));
    this.results.write(report(DRIFT), this.directory.resolve("model-parity.json"));

    assertThat(publish(reporterFor(repo)).call()).isEqualTo(ModelParityExitCodes.FAILED);
  }

  private static ModelParityReport report(ModelDifference... differences) {
    return new ModelParityReport("2.108.0", null, DoclingDocument.class.getName(), List.of(differences));
  }

  // The second call fails, so a test notices a second comparison.
  private static ModelParityChecker checkerReturning(ModelParityReport report) {
    var checker = mock(ModelParityChecker.class);
    when(checker.check(any(Path.class), eq(DoclingDocument.class), eq("2.108.0")))
        .thenReturn(report)
        .thenThrow(new AssertionError("The model was compared twice"));

    return checker;
  }

  private static ModelParityIssueReporter reporterFor(GHRepository repo) {
    return new ModelParityIssueReporter(mock(Config.class)) {
      @Override
      protected GHRepository openRepository() {
        return repo;
      }
    };
  }

  private ModelParityCommand compare(ModelParityChecker checker, Path metadata) {
    var command = new ModelParityCommand(checker, this.results);
    // Never read: the checker is a mock, so the schema doesn't exist.
    command.schema = this.directory.resolve("DoclingDocument.json");
    command.doclingCoreVersion = "2.108.0";
    command.reportOutput = this.directory.resolve("model-parity.md");
    command.resultOutput = this.directory.resolve("model-parity.json");
    command.metadataOutput = metadata;
    command.reportOnly = true;

    return command;
  }

  private ModelParityPublishCommand publish(ModelParityIssueReporter reporter) {
    var command = new ModelParityPublishCommand(this.results, reporter);
    command.result = this.directory.resolve("model-parity.json");

    return command;
  }

  private static Map<String, String> metadataOf(Path file) throws IOException {
    var metadata = new java.util.LinkedHashMap<String, String>();

    for (var line : Files.readAllLines(file)) {
      var separator = line.indexOf('=');
      metadata.put(line.substring(0, separator), line.substring(separator + 1));
    }

    return metadata;
  }
}
