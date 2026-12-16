package ai.docling.client.tester.parity.command;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import ai.docling.client.tester.parity.service.ModelParityResults;
import ai.docling.core.DoclingDocument;

@EnabledIfSystemProperty(named = "parity.metadata", matches = ".+")
class ModelParitySmokeTests {
  @Test
  void savedReportMatchesTheWeeklySummaryAndMetadata() throws IOException {
    var metadata = Path.of(System.getProperty("parity.metadata"));
    var markdown = Path.of(System.getProperty("parity.report"));
    var result = Path.of(System.getProperty("parity.result"));
    var mapper = JsonMapper.builder()
        .build();
    var results = new ModelParityResults(mapper);
    var report = results.read(result);
    var expectedMarkdown = report.toMarkdown()
        .getBytes(StandardCharsets.UTF_8);

    assertThat(report.javaModel())
        .isEqualTo(DoclingDocument.class.getName());
    assertThat(report.doclingCoreVersion())
        .isEqualTo(System.getProperty("parity.version"));
    assertThat(Files.readAllBytes(markdown))
        .isNotEmpty()
        .isEqualTo(expectedMarkdown);

    // @formatter:off
    assertThat(Files.readAllLines(metadata))
        .containsExactlyInAnyOrder(
            "report-path=%s".formatted(markdown),
            "result-path=%s".formatted(result),
            "drift-count=%d".formatted(report.drift().size()),
            "note-count=%d".formatted(report.notes().size()),
            "has-findings=%s".formatted(!report.isInSync()));
    // @formatter:on
  }
}
