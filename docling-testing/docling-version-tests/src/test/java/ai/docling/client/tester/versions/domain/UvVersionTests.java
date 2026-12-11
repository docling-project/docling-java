package ai.docling.client.tester.versions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ai.docling.client.tester.versions.command.UvVersionConverter;

class UvVersionTests {
  @ParameterizedTest
  @ValueSource(strings = {
      "0.13.13",
      "1.0.0",
      "10.20.30"
  })
  void acceptsAReleaseVersion(String value) {
    assertThat(new UvVersion(value).value())
        .isEqualTo(value);
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "",
      "latest",
      "0.13",
      "v0.13.13",
      "0.13.13-rc1",
      "0.13.13/../../x",
      "0.13.13\n"
  })
  void rejectsAnythingElse(String value) {
    assertThatThrownBy(() -> new UvVersion(value))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("is not a uv release version")
        .hasMessageContaining("0.13.13");
  }

  @Test
  void rejectsNull() {
    assertThatThrownBy(() -> new UvVersion(null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void theConverterStripsSurroundingWhitespace() {
    assertThat(new UvVersionConverter().convert(" 0.13.13 "))
        .isEqualTo(new UvVersion("0.13.13"));
  }
}
