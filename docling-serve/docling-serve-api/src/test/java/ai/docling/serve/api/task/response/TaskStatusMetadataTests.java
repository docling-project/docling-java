package ai.docling.serve.api.task.response;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link TaskStatusMetadata}.
 */
class TaskStatusMetadataTests {

  @Test
  void createTaskStatusMetadataWithAllFields() {
    TaskStatusMetadata metadata = TaskStatusMetadata.builder()
        .numDocs(10L)
        .numProcessed(8L)
        .numSucceeded(5L)
        .numPartiallySucceeded(2L)
        .numFailed(1L)
        .build();

    assertThat(metadata.getNumDocs()).isEqualTo(10L);
    assertThat(metadata.getNumProcessed()).isEqualTo(8L);
    assertThat(metadata.getNumSucceeded()).isEqualTo(5L);
    assertThat(metadata.getNumPartiallySucceeded()).isEqualTo(2L);
    assertThat(metadata.getNumFailed()).isEqualTo(1L);
  }

  @Test
  void createTaskStatusMetadataWithNullFields() {
    TaskStatusMetadata metadata = TaskStatusMetadata.builder().build();

    assertThat(metadata.getNumDocs()).isNull();
    assertThat(metadata.getNumProcessed()).isNull();
    assertThat(metadata.getNumSucceeded()).isNull();
    assertThat(metadata.getNumPartiallySucceeded()).isNull();
    assertThat(metadata.getNumFailed()).isNull();
  }

}
