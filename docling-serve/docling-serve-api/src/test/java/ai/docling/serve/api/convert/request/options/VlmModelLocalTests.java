package ai.docling.serve.api.convert.request.options;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link VlmModelLocal}.
 */
class VlmModelLocalTests {

  @Test
  void createLocalWithAllFields() {
    String repoId = "ibm-granite/granite-docling-258M";
    String prompt = "Convert this image to markdown";
    Integer scale = 2;
    ResponseFormat responseFormat = ResponseFormat.DOCTAGS;
    VlmModelLocal.InferenceFramework inferenceFramework = VlmModelLocal.InferenceFramework.TRANSFORMERS;
    VlmModelLocal.TransformersModelType transformersModelType = VlmModelLocal.TransformersModelType.AUTOMODEL_VISION2SEQ;
    Map<String, Object> extraGenerationConfig = Map.of("max_new_tokens", 4096);
    Double temperature = 0.2;

    VlmModelLocal local = VlmModelLocal.builder()
        .repoId(repoId)
        .prompt(prompt)
        .scale(scale)
        .responseFormat(responseFormat)
        .inferenceFramework(inferenceFramework)
        .transformersModelType(transformersModelType)
        .extraGenerationConfig(extraGenerationConfig)
        .temperature(temperature)
        .build();

    assertThat(local.getRepoId()).isEqualTo(repoId);
    assertThat(local.getPrompt()).isEqualTo(prompt);
    assertThat(local.getScale()).isEqualTo(scale);
    assertThat(local.getResponseFormat()).isEqualTo(responseFormat);
    assertThat(local.getInferenceFramework()).isEqualTo(inferenceFramework);
    assertThat(local.getTransformersModelType()).isEqualTo(transformersModelType);
    assertThat(local.getExtraGenerationConfig()).isEqualTo(extraGenerationConfig);
    assertThat(local.getTemperature()).isEqualTo(temperature);
  }

  @Test
  void createLocalWithNoFieldsLeavesEverythingNull() {
    VlmModelLocal local = VlmModelLocal.builder().build();

    assertThat(local.getRepoId()).isNull();
    assertThat(local.getPrompt()).isNull();
    assertThat(local.getScale()).isNull();
    assertThat(local.getResponseFormat()).isNull();
    assertThat(local.getInferenceFramework()).isNull();
    assertThat(local.getTransformersModelType()).isNull();
    assertThat(local.getExtraGenerationConfig()).isNotNull().isEmpty();
    assertThat(local.getTemperature()).isNull();
  }

  @Test
  void vlmModelLocalIsImmutable() {
    Map<String, Object> extraGenerationConfig = new HashMap<>(Map.of("max_new_tokens", 4096));

    VlmModelLocal local = VlmModelLocal.builder()
        .repoId("ibm-granite/granite-docling-258M")
        .extraGenerationConfig(extraGenerationConfig)
        .build();

    assertThat(local.getExtraGenerationConfig()).isEqualTo(extraGenerationConfig);

    extraGenerationConfig.put("temperature", 0.8);

    assertThat(local.getExtraGenerationConfig()).hasSize(1);
    assertThat(local.getExtraGenerationConfig()).doesNotContainKey("temperature");
  }

}
