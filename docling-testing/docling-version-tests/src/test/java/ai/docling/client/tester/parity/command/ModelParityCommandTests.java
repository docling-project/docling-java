package ai.docling.client.tester.parity.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kohsuke.github.GHException;
import org.kohsuke.github.GHIssue;
import org.kohsuke.github.GHIssueQueryBuilder;
import org.kohsuke.github.GHIssueState;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.PagedIterable;
import org.kohsuke.github.PagedIterator;

import ai.docling.client.tester.config.Config;
import ai.docling.client.tester.parity.domain.ModelParityExitCodes;
import ai.docling.client.tester.parity.service.ModelParityChecker;
import ai.docling.client.tester.parity.service.ModelParityIssueReporter;

class ModelParityCommandTests {
  @Test
  @SuppressWarnings("unchecked")
  void returnsFailedWhenPagingThroughIssuesThrowsAfterTheReportIsWritten(@TempDir Path directory) throws IOException {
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

    var reporter = new ModelParityIssueReporter(mock(Config.class)) {
      @Override
      protected GHRepository openRepository() {
        return repo;
      }
    };
    var command = new ModelParityCommand(new ModelParityChecker(JsonMapper.builder().build()), reporter);
    command.schema = Files.writeString(directory.resolve("DoclingDocument.json"), """
        {"title": "DoclingDocument", "required": ["name"], "properties": {"name": {"type": "string"}, "summary": {"type": "string"}}}
        """);
    command.doclingCoreVersion = "2.108.0";
    command.reportOutput = directory.resolve("model-parity.md");
    command.reportOnly = true;
    command.createGithubIssue = true;

    assertThat(command.call()).isEqualTo(ModelParityExitCodes.FAILED);
    assertThat(command.reportOutput).exists();
  }
}
