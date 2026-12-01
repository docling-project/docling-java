package ai.docling.serve.api.task.response;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link TaskStatusPollResponse}.
 */
class TaskStatusPollResponseTests {

  @Test
  void createTaskStatusPollResponseWithFailure() {
    TaskFailureInfo failure = TaskFailureInfo.builder()
        .category(FailureCategory.SOURCE_UNAVAILABLE)
        .message("Source document could not be reached.")
        .retryable(true)
        .phase(FailurePhase.SOURCE_ENUMERATION)
        .build();

    TaskStatusPollResponse response = TaskStatusPollResponse.builder()
        .taskId("1")
        .taskStatus(TaskStatus.FAILURE)
        .errorMessage("Internal processing error.")
        .failure(failure)
        .build();

    assertThat(response.getFailure()).isEqualTo(failure);
  }

  @Test
  void createTaskStatusPollResponseWithoutFailure() {
    TaskStatusPollResponse response = TaskStatusPollResponse.builder()
        .taskId("1")
        .taskStatus(TaskStatus.SUCCESS)
        .build();

    assertThat(response.getFailure()).isNull();
  }

}
