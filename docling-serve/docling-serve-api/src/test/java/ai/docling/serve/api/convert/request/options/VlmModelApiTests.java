package ai.docling.serve.api.convert.request.options;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link VlmModelApi}.
 */
class VlmModelApiTests {

  @Test
  void createApiWithAllFields() {
    URI url = URI.create("https://api.example.com/v1/chat/completions");
    Map<String, Object> headers = Map.of("Authorization", "Bearer token123");
    Map<String, Object> params = Map.of("model", "granite-docling");
    Duration timeout = Duration.ofSeconds(60);
    Integer concurrency = 4;
    String prompt = "Convert this image to markdown";
    Integer scale = 2;
    ResponseFormat responseFormat = ResponseFormat.MARKDOWN;
    Double temperature = 0.2;

    VlmModelApi api = VlmModelApi.builder()
        .url(url)
        .headers(headers)
        .params(params)
        .timeout(timeout)
        .concurrency(concurrency)
        .prompt(prompt)
        .scale(scale)
        .responseFormat(responseFormat)
        .temperature(temperature)
        .build();

    assertThat(api.getUrl()).isEqualTo(url);
    assertThat(api.getHeaders()).isEqualTo(headers);
    assertThat(api.getParams()).isEqualTo(params);
    assertThat(api.getTimeout()).isEqualTo(timeout);
    assertThat(api.getConcurrency()).isEqualTo(concurrency);
    assertThat(api.getPrompt()).isEqualTo(prompt);
    assertThat(api.getScale()).isEqualTo(scale);
    assertThat(api.getResponseFormat()).isEqualTo(responseFormat);
    assertThat(api.getTemperature()).isEqualTo(temperature);
  }

  @Test
  void createApiWithNoFieldsLeavesEverythingNull() {
    VlmModelApi api = VlmModelApi.builder().build();

    assertThat(api.getUrl()).isNull();
    assertThat(api.getHeaders()).isNotNull().isEmpty();
    assertThat(api.getParams()).isNotNull().isEmpty();
    assertThat(api.getTimeout()).isNull();
    assertThat(api.getConcurrency()).isNull();
    assertThat(api.getPrompt()).isNull();
    assertThat(api.getScale()).isNull();
    assertThat(api.getResponseFormat()).isNull();
    assertThat(api.getTemperature()).isNull();
  }

  @Test
  void vlmModelApiIsImmutable() {
    Map<String, Object> headers = new HashMap<>(Map.of("Authorization", "Bearer original"));
    Map<String, Object> params = new HashMap<>(Map.of("model", "original-model"));

    VlmModelApi api = VlmModelApi.builder()
        .url(URI.create("https://api.example.com/v1/chat/completions"))
        .headers(headers)
        .params(params)
        .build();

    assertThat(api.getHeaders()).isEqualTo(headers);
    assertThat(api.getParams()).isEqualTo(params);

    headers.put("X-Custom-Header", "modified");
    params.put("temperature", 0.8);

    assertThat(api.getHeaders()).hasSize(1);
    assertThat(api.getHeaders().get("Authorization")).isEqualTo("Bearer original");
    assertThat(api.getParams()).hasSize(1);
    assertThat(api.getParams().get("model")).isEqualTo("original-model");
  }

}
