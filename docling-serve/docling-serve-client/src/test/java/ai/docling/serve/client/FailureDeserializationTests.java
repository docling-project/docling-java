package ai.docling.serve.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.DeserializationFeature;

import ai.docling.serve.api.task.response.FailureCategory;
import ai.docling.serve.api.task.response.FailurePhase;
import ai.docling.serve.api.task.response.TaskFailureInfo;
import ai.docling.serve.api.task.response.TaskStatusPollResponse;

/**
 * Verifies that {@link TaskStatusPollResponse#getFailure()}, {@link FailureCategory} and
 * {@link FailurePhase} deserialize correctly with both Jackson 2 and Jackson 3, including
 * unrecognized enum values falling back to {@code UNKNOWN} rather than failing deserialization
 * when the default mapper configuration used by {@link DoclingServeJackson2Client} and
 * {@link DoclingServeJackson3Client} is applied.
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

  private final com.fasterxml.jackson.databind.json.JsonMapper jackson2Mapper = com.fasterxml.jackson.databind.json.JsonMapper.builder()
      .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
      .configure(DeserializationFeature.READ_UNKNOWN_ENUM_VALUES_USING_DEFAULT_VALUE, true)
      .build();

  private final tools.jackson.databind.json.JsonMapper jackson3Mapper = tools.jackson.databind.json.JsonMapper.builder()
      .enable(tools.jackson.databind.cfg.EnumFeature.READ_UNKNOWN_ENUM_VALUES_USING_DEFAULT_VALUE)
      .build();

  @Test
  void jackson2DeserializesKnownFailureValues() throws Exception {
    var json = TASK_STATUS_WITH_FAILURE_JSON.formatted("source_unavailable", "source_enumeration");

    var response = this.jackson2Mapper.readValue(json, TaskStatusPollResponse.class);

    assertFailure(response.getFailure(), FailureCategory.SOURCE_UNAVAILABLE, FailurePhase.SOURCE_ENUMERATION);
  }

  @Test
  void jackson2DeserializesUnrecognizedFailureValuesAsUnknown() throws Exception {
    var json = TASK_STATUS_WITH_FAILURE_JSON.formatted("a_future_category", "a_future_phase");

    var response = this.jackson2Mapper.readValue(json, TaskStatusPollResponse.class);

    assertFailure(response.getFailure(), FailureCategory.UNKNOWN, FailurePhase.UNKNOWN);
  }

  @Test
  void jackson3DeserializesKnownFailureValues() {
    var json = TASK_STATUS_WITH_FAILURE_JSON.formatted("source_unavailable", "source_enumeration");

    var response = this.jackson3Mapper.readValue(json, TaskStatusPollResponse.class);

    assertFailure(response.getFailure(), FailureCategory.SOURCE_UNAVAILABLE, FailurePhase.SOURCE_ENUMERATION);
  }

  @Test
  void jackson3DeserializesUnrecognizedFailureValuesAsUnknown() {
    var json = TASK_STATUS_WITH_FAILURE_JSON.formatted("a_future_category", "a_future_phase");

    var response = this.jackson3Mapper.readValue(json, TaskStatusPollResponse.class);

    assertFailure(response.getFailure(), FailureCategory.UNKNOWN, FailurePhase.UNKNOWN);
  }

  private static void assertFailure(TaskFailureInfo failure, FailureCategory category, FailurePhase phase) {
    assertThat(failure.getCategory()).isEqualTo(category);
    assertThat(failure.getPhase()).isEqualTo(phase);
    assertThat(failure.getMessage()).isEqualTo("Source document could not be reached.");
    assertThat(failure.isRetryable()).isTrue();
    assertThat(failure.getDetails()).isEqualTo(Map.of("source_kind", "http"));
  }
}
