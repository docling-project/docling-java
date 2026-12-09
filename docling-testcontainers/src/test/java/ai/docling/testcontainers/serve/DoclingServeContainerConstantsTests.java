package ai.docling.testcontainers.serve;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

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
  void publicImageConstantsAreUsableInAnnotations() {
    var pin = AnnotatedConsumer.class.getAnnotation(ImagePin.class);

    assertThat(pin)
        .isNotNull()
        .extracting(ImagePin::version, ImagePin::image)
        .containsExactly(DoclingServeContainerConfig.DOCLING_IMAGE_VERSION, DoclingServeContainerConfig.DOCLING_IMAGE);

    assertThat(pin.image())
        .isEqualTo("ghcr.io/docling-project/docling-serve:%s".formatted(pin.version()));
  }

  @Test
  void imageVersionMatchesTheConfiguredTag() {
    // Gradle passes doclingServeTag from the root gradle.properties. Running the test outside Gradle skips this check instead of passing silently.
    var configuredTag = System.getProperty("docling.serve.tag");
    assumeThat(configuredTag)
        .isNotBlank();

    assertThat(DoclingServeContainerConfig.DOCLING_IMAGE_VERSION)
        .isEqualTo(configuredTag);
  }
}
