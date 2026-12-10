package ai.docling.client.tester.versions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ResolvedPythonTests {
  @ParameterizedTest
  @ValueSource(strings = {
      "3.12",
      "3.12\n",
      "  3.13  \r\n",
      "3.12.4",
      "# Python used by the image\n\n3.12\n"
  })
  void readsTheMinor(String content) {
    assertThat(ResolvedPython.parseMinor("v1.41.0", content))
        .matches("3\\.1[23]");
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "",
      "3",
      "3.12.x",
      "3.12.4.1",
      "# only a comment",
      "cpython-3.12",
      "3.12\n3.13\n",
      "<!DOCTYPE html>"
  })
  void rejectsAnythingButASingleMinor(String content) {
    assertThatThrownBy(() -> ResolvedPython.parseMinor("v1.41.0", content))
        .isInstanceOf(MalformedPythonVersionException.class)
        .hasMessageContaining("v1.41.0")
        .hasMessageContaining("major.minor");
  }
}
