package ai.docling.serve.api;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import org.junit.jupiter.api.Test;

import ai.docling.serve.api.spi.DoclingServeApiProvider;

class DoclingServeApiTests {
  @Test
  void noProviderFound() {
    assertThatExceptionOfType(IllegalStateException.class)
        .isThrownBy(() -> DoclingServeApi.builder().build())
        .withMessage(
            "No instance of %s found to build a %s instance. You are probably missing a library on your classpath.", DoclingServeApiProvider.class
                .getName(), DoclingServeApi.class.getName());
  }
}
