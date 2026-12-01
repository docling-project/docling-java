package ai.docling.serve.api.convert.response;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import ai.docling.serve.api.task.response.FailureCategory;

/**
 * Unit tests for {@link ErrorItem}.
 */
class ErrorItemTests {

  @Test
  void createErrorItemWithAllFields() {
    String componentType = "parser";
    String errorMessage = "Failed to parse document structure";
    String moduleName = "docling.core.parser";
    FailureCategory category = FailureCategory.BACKEND_FAILURE;
    Integer pageNo = 3;

    ErrorItem errorItem = ErrorItem.builder()
        .componentType(componentType)
        .errorMessage(errorMessage)
        .moduleName(moduleName)
        .category(category)
        .pageNo(pageNo)
        .build();

    assertThat(errorItem.getComponentType()).isEqualTo(componentType);
    assertThat(errorItem.getErrorMessage()).isEqualTo(errorMessage);
    assertThat(errorItem.getModuleName()).isEqualTo(moduleName);
    assertThat(errorItem.getCategory()).isEqualTo(category);
    assertThat(errorItem.getPageNo()).isEqualTo(pageNo);
  }

  @Test
  void createErrorItemWithNullFields() {
    ErrorItem errorItem = ErrorItem.builder().build();

    assertThat(errorItem.getComponentType()).isNull();
    assertThat(errorItem.getErrorMessage()).isNull();
    assertThat(errorItem.getModuleName()).isNull();
    assertThat(errorItem.getCategory()).isNull();
    assertThat(errorItem.getPageNo()).isNull();
  }

  @Test
  void createErrorItemWithEmptyFields() {
    String componentType = "";
    String errorMessage = "";
    String moduleName = "";

    ErrorItem errorItem = ErrorItem.builder()
        .componentType(componentType)
        .errorMessage(errorMessage)
        .moduleName(moduleName)
        .build();

    assertThat(errorItem.getComponentType()).isEmpty();
    assertThat(errorItem.getErrorMessage()).isEmpty();
    assertThat(errorItem.getModuleName()).isEmpty();
  }

}
