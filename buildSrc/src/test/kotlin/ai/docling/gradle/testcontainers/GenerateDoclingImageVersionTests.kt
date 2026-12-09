package ai.docling.gradle.testcontainers

import java.nio.file.Path

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class GenerateDoclingImageVersionTests {
  @Test
  fun generatesPackagePrivateConstantFromTrimmedTag(@TempDir tempDir: Path) {
    val task = createTask(tempDir, "  v1.41.0  ")

    task.generate()

    val generatedFile = tempDir.resolve("out/ai/docling/testcontainers/serve/config/DoclingServeImageVersion.java")
    assertThat(generatedFile)
      .isRegularFile()
      .hasContent(
        """
        package ai.docling.testcontainers.serve.config;

        final class DoclingServeImageVersion {
          // The docling-serve value
          static final String VALUE = "v1.41.0";

          private DoclingServeImageVersion() {
          }
        }
        """.trimIndent() + "\n"
      )
  }

  @ParameterizedTest
  @ValueSource(strings = ["", "   ", "\t\n"])
  fun rejectsBlankTag(tag: String, @TempDir tempDir: Path) {
    val task = createTask(tempDir, tag)

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("must not be blank")
  }

  @ParameterizedTest
  @ValueSource(strings = ["v1.41.0\"+x", "v1.41.0\\n", "v1.41.0\nv2", "v1.41.0\rv2"])
  fun rejectsTagWithInvalidCharacters(tag: String, @TempDir tempDir: Path) {
    val task = createTask(tempDir, tag)

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("contains invalid characters")
  }

  private fun createTask(tempDir: Path, tag: String): GenerateDoclingImageVersion {
    val project = ProjectBuilder.builder()
      .withProjectDir(tempDir.toFile())
      .build()

    return project.tasks.register("generateDoclingImageVersion", GenerateDoclingImageVersion::class.java) {
      doclingServeTag.set(tag)
      outputDirectory.set(tempDir.resolve("out").toFile())
    }.get()
  }
}
