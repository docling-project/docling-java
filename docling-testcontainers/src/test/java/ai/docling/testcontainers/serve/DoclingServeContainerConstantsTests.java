package ai.docling.testcontainers.serve;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

import org.junit.jupiter.api.Test;

import ai.docling.testcontainers.serve.config.DoclingServeContainerConfig;

class DoclingServeContainerConstantsTests {

  @Retention(RetentionPolicy.RUNTIME)
  private @interface ImagePin {
    String version();

    String image();
  }

  @ImagePin(version = DoclingServeContainerConfig.DOCLING_IMAGE_VERSION, image = DoclingServeContainerConfig.DOCLING_IMAGE)
  private static final class AnnotatedConsumer {
  }

  @Test
  void publicImageConstantsAreUsableInAnnotationsAndMatchConfiguredTag() {
    var pin = AnnotatedConsumer.class.getAnnotation(ImagePin.class);
    var configuredTag = System.getProperty("docling.serve.tag");

    assertThat(pin)
        .isNotNull();
    assertThat(pin.version())
        .isNotBlank()
        .isEqualTo(DoclingServeContainerConfig.DOCLING_IMAGE_VERSION);
    assertThat(pin.image())
        .isEqualTo("ghcr.io/docling-project/docling-serve:%s".formatted(pin.version()))
        .isEqualTo(DoclingServeContainerConfig.DOCLING_IMAGE);

    if (configuredTag != null) {
      assertThat(pin.version())
          .isEqualTo(configuredTag);
    }
  }
}
