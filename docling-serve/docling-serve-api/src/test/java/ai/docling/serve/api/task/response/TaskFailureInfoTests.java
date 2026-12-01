package ai.docling.serve.api.task.response;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link TaskFailureInfo}.
 */
class TaskFailureInfoTests {

  @Test
  void createTaskFailureInfoWithAllFields() {
    FailureCategory category = FailureCategory.TIMEOUT;
    String message = "Task exceeded the allowed execution time.";
    FailurePhase phase = FailurePhase.EXECUTION;
    Map<String, String> details = Map.of("timeout_class", "TimeoutError");

    TaskFailureInfo failure = TaskFailureInfo.builder()
        .category(category)
        .message(message)
        .retryable(true)
        .phase(phase)
        .details(details)
        .build();

    assertThat(failure.getCategory()).isEqualTo(category);
    assertThat(failure.getMessage()).isEqualTo(message);
    assertThat(failure.isRetryable()).isTrue();
    assertThat(failure.getPhase()).isEqualTo(phase);
    assertThat(failure.getDetails()).isEqualTo(details);
  }

  @Test
  void createTaskFailureInfoWithNullFields() {
    TaskFailureInfo failure = TaskFailureInfo.builder().build();

    assertThat(failure.getCategory()).isNull();
    assertThat(failure.getMessage()).isNull();
    assertThat(failure.isRetryable()).isFalse();
    assertThat(failure.getPhase()).isNull();
    assertThat(failure.getDetails()).isNull();
  }

  @Test
  void createTaskFailureInfoWithEmptyDetails() {
    TaskFailureInfo failure = TaskFailureInfo.builder()
        .details(Map.of())
        .build();

    assertThat(failure.getDetails()).isEmpty();
  }

}
