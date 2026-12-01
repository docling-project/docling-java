package ai.docling.serve.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ai.docling.serve.api.task.response.FailureCategory;
import ai.docling.serve.api.task.response.FailurePhase;
import ai.docling.serve.api.task.response.TaskFailureInfo;
import ai.docling.serve.api.task.response.TaskStatusPollResponse;

/**
 * Verifies that {@link TaskStatusPollResponse#getFailure()}, {@link FailureCategory} and
 * {@link FailurePhase} deserialize correctly.
 *
 * <p>Every case runs through a default-built {@link DoclingServeJackson2Client} and
 * {@link DoclingServeJackson3Client} rather than a mapper configured by the test, so that
 * dropping the unknown-enum fallback from either client's default mapper fails these tests.
 */
class FailureDeserializationTests {
  private static final String TASK_STATUS_WITH_FAILURE_JSON = """
      {
        "task_id": "1",
        "task_status": "failure",
        "error_message": "Internal processing error.",
        "failure": {
          "category": "%s",
          "message": "Source document could not be reached.",
          "retryable": true,
          "phase": "%s",
          "details": {"source_kind": "http"}
        }
      }
      """;

  private final DoclingServeJackson2Client jackson2Client = DoclingServeJackson2Client.builder()
      .baseUrl(URI.create("http://localhost"))
      .build();

  private final DoclingServeJackson3Client jackson3Client = DoclingServeJackson3Client.builder()
      .baseUrl(URI.create("http://localhost"))
      .build();

  @Test
  void jackson2DeserializesKnownFailureValues() {
    var failure = readFailure(this.jackson2Client, "source_unavailable", "source_enumeration");

    assertFailure(failure, FailureCategory.SOURCE_UNAVAILABLE, FailurePhase.SOURCE_ENUMERATION);
  }

  @Test
  void jackson2DeserializesUnrecognizedFailureValuesAsUnknown() {
    var failure = readFailure(this.jackson2Client, "a_future_category", "a_future_phase");

    assertFailure(failure, FailureCategory.UNKNOWN, FailurePhase.UNKNOWN);
  }

  @Test
  void jackson3DeserializesKnownFailureValues() {
    var failure = readFailure(this.jackson3Client, "source_unavailable", "source_enumeration");

    assertFailure(failure, FailureCategory.SOURCE_UNAVAILABLE, FailurePhase.SOURCE_ENUMERATION);
  }

  @Test
  void jackson3DeserializesUnrecognizedFailureValuesAsUnknown() {
    var failure = readFailure(this.jackson3Client, "a_future_category", "a_future_phase");

    assertFailure(failure, FailureCategory.UNKNOWN, FailurePhase.UNKNOWN);
  }

  private static TaskFailureInfo readFailure(DoclingServeClient client, String category, String phase) {
    var json = TASK_STATUS_WITH_FAILURE_JSON.formatted(category, phase);
    return client.readValue(json, TaskStatusPollResponse.class).getFailure();
  }

  private static void assertFailure(TaskFailureInfo failure, FailureCategory category, FailurePhase phase) {
    assertThat(failure).isNotNull();
    assertThat(failure.getCategory()).isEqualTo(category);
    assertThat(failure.getPhase()).isEqualTo(phase);
    assertThat(failure.getMessage()).isEqualTo("Source document could not be reached.");
    assertThat(failure.isRetryable()).isTrue();
    assertThat(failure.getDetails()).isEqualTo(Map.of("source_kind", "http"));
  }
}
