package ai.docling.gradle.wcwidth

import java.nio.file.Path

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class GenerateWcWidthTablesTests {
  @Test
  fun rendersTablesFromJson(@TempDir tempDir: Path) {
    val task = createTask(tempDir, fixture(zeroWidth = "[0, 0, 768, 879, 1155, 1161, 1425, 1469, 1471, 1471, 1473, 1474, 1476, 1477, 1479, 1479, 1552, 1562]"))

    task.generate()

    val generatedFile = tempDir.resolve("out/ai/docling/core/WcWidthTables.java")
    assertThat(generatedFile)
      .isRegularFile()
      .hasContent(
        """
        package ai.docling.core;

        @javax.annotation.processing.Generated(value = ":docling-core:generateWcWidthTables", comments = "wcwidth 0.9.5")
        final class WcWidthTables {
          // Generated from wcwidth 0.9.5 by :docling-core:generateWcWidthTables. Do not edit.
          static final int[] CONTROL = {
              0x1, 0x1F, 0x7F, 0x9F,
          };

          static final int[] ZERO_WIDTH = {
              0x0, 0x0, 0x300, 0x36F, 0x483, 0x489, 0x591, 0x5BD,
              0x5BF, 0x5BF, 0x5C1, 0x5C2, 0x5C4, 0x5C5, 0x5C7, 0x5C7,
              0x610, 0x61A,
          };

          static final int[] WIDE = {
              0x1100, 0x115F,
          };

          static final int[] EMOJI_ZWJ = {
              0x2640, 0x2640,
          };

          static final int[] VIRAMA = {
              0x94D, 0x94D,
          };

          static final int[] SPACING_MARK = {
              0x903, 0x903,
          };

          static final int[] VS16_NARROW_TO_WIDE = {
              0x23, 0x23,
          };

          static final int[] VS15_WIDE_TO_NARROW = {
              0x231A, 0x231B,
          };

          static final int REGIONAL_INDICATOR_FIRST = 0x1F1E6;
          static final int REGIONAL_INDICATOR_LAST = 0x1F1FF;
          static final int FITZPATRICK_FIRST = 0x1F3FB;
          static final int FITZPATRICK_LAST = 0x1F3FF;

          private WcWidthTables() {
          }
        }
        """.trimIndent() + "\n"
      )
  }

  @Test
  fun usesLfEndingsAndFinalNewline(@TempDir tempDir: Path) {
    createTask(tempDir, fixture()).generate()

    val content = tempDir.resolve("out/ai/docling/core/WcWidthTables.java").toFile().readText()

    assertThat(content).doesNotContain("\r").endsWith("}\n").doesNotEndWith("\n\n")
  }

  @Test
  fun rendersDeterministically(@TempDir tempDir: Path) {
    val first = GenerateWcWidthTables.render(fixture(), ":docling-core:generateWcWidthTables")
    val second = GenerateWcWidthTables.render(fixture(), ":docling-core:generateWcWidthTables")

    assertThat(first).isEqualTo(second)
  }

  @Test
  fun rejectsMalformedJson(@TempDir tempDir: Path) {
    val task = createTask(tempDir, "{ \"wcwidthVersion\": ")

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("malformed")
  }

  @Test
  fun rejectsNonObjectJson(@TempDir tempDir: Path) {
    val task = createTask(tempDir, "[1, 2]")

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("must be an object")
  }

  @ParameterizedTest
  @ValueSource(strings = ["control", "zeroWidth", "wide", "emojiZwj", "virama", "spacingMark", "vs16NarrowToWide", "vs15WideToNarrow"])
  fun rejectsMissingTable(field: String, @TempDir tempDir: Path) {
    val task = createTask(tempDir, fixture().replace("\"$field\":", "\"other\":"))

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("missing array '$field'")
  }

  @ParameterizedTest
  @ValueSource(strings = ["regionalIndicatorFirst", "regionalIndicatorLast", "fitzpatrickFirst", "fitzpatrickLast"])
  fun rejectsMissingBound(field: String, @TempDir tempDir: Path) {
    val task = createTask(tempDir, fixture().replace("\"$field\":", "\"other\":"))

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("'$field'")
  }

  @Test
  fun rejectsMissingVersion(@TempDir tempDir: Path) {
    val task = createTask(tempDir, fixture().replace("\"wcwidthVersion\":", "\"other\":"))

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("missing 'wcwidthVersion'")
  }

  @Test
  fun rejectsVersionWithInvalidCharacters(@TempDir tempDir: Path) {
    val task = createTask(tempDir, fixture().replace("0.9.5", "0.9.5\\\"+x"))

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("invalid characters")
  }

  @Test
  fun rejectsOddLengthRanges(@TempDir tempDir: Path) {
    val task = createTask(tempDir, fixture(wide = "[4352, 4447, 4448]"))

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("'wide'")
      .hasMessageContaining("pairs")
  }

  @Test
  fun rejectsInvertedRanges(@TempDir tempDir: Path) {
    val task = createTask(tempDir, fixture(wide = "[4447, 4352]"))

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("inverted range")
  }

  @ParameterizedTest
  @ValueSource(strings = ["[4448, 4500, 4352, 4447]", "[4352, 4447, 4447, 4500]", "[4352, 4447, 4400, 4500]"])
  fun rejectsUnorderedOrOverlappingRanges(wide: String, @TempDir tempDir: Path) {
    val task = createTask(tempDir, fixture(wide = wide))

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("'wide'")
      .hasMessageContaining("ascending, non-overlapping ranges")
  }

  @Test
  fun acceptsAdjacentRanges(@TempDir tempDir: Path) {
    assertThat(GenerateWcWidthTables.render(fixture(wide = "[4352, 4447, 4448, 4500]"), ":g"))
      .contains("static final int[] WIDE = {\n      0x1100, 0x115F, 0x1160, 0x1194,\n  };")
  }

  @Test
  fun defaultsGeneratedByToTheTaskPath(@TempDir tempDir: Path) {
    val project = ProjectBuilder.builder()
      .withProjectDir(tempDir.toFile())
      .build()
    val task = project.tasks.register("generateWcWidthTables", GenerateWcWidthTables::class.java).get()

    assertThat(task.generatedBy.get()).isEqualTo(":generateWcWidthTables")
  }

  @ParameterizedTest
  @ValueSource(strings = ["-1", "1114112", "\"x\"", "1.5", "null"])
  fun rejectsInvalidCodePoints(value: String, @TempDir tempDir: Path) {
    val task = createTask(tempDir, fixture(wide = "[$value, 4447]"))

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("code point")
  }

  @Test
  fun rejectsInvalidBound(@TempDir tempDir: Path) {
    val task = createTask(tempDir, fixture().replace("\"fitzpatrickLast\": 127999", "\"fitzpatrickLast\": \"x\""))

    assertThatThrownBy { task.generate() }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("'fitzpatrickLast'")
  }

  private fun fixture(zeroWidth: String = "[0, 0, 768, 879]", wide: String = "[4352, 4447]"): String =
    """
    {
      "wcwidthVersion": "0.9.5",
      "control": [1, 31, 127, 159],
      "zeroWidth": $zeroWidth,
      "wide": $wide,
      "emojiZwj": [9792, 9792],
      "virama": [2381, 2381],
      "spacingMark": [2307, 2307],
      "vs16NarrowToWide": [35, 35],
      "vs15WideToNarrow": [8986, 8987],
      "regionalIndicatorFirst": 127462,
      "regionalIndicatorLast": 127487,
      "fitzpatrickFirst": 127995,
      "fitzpatrickLast": 127999
    }
    """.trimIndent()

  private fun createTask(tempDir: Path, json: String): GenerateWcWidthTables {
    val project = ProjectBuilder.builder()
      .withName("docling-core")
      .withProjectDir(tempDir.toFile())
      .build()
    val input = tempDir.resolve("tables.json").toFile().apply { writeText(json) }

    return project.tasks.register("generateWcWidthTables", GenerateWcWidthTables::class.java) {
      tablesJson.set(input)
      outputDirectory.set(tempDir.resolve("out").toFile())
      generatedBy.set(":docling-core:generateWcWidthTables")
    }.get()
  }
}
