package ai.docling.gradle.wcwidth

import groovy.json.JsonSlurper

import ai.docling.gradle.generate.GeneratedSourceRoot
import ai.docling.gradle.generate.OutputKind

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Renders the package-private `ai.docling.core.WcWidthTables` class from the JSON that
 * `generate_wcwidth_tables.py` emits, so the Unicode tables used by `WcWidth` are
 * derived from the pinned `wcwidthVersion` instead of being pasted in by hand.
 *
 * Every table must hold ascending, non-overlapping ranges, because `WcWidth` searches them with a binary search.
 */
@CacheableTask
abstract class GenerateWcWidthTables : DefaultTask(), GeneratedSourceRoot {
  /** The JSON written by `generate_wcwidth_tables.py`. */
  @get:InputFile
  @get:PathSensitive(PathSensitivity.NONE)
  abstract val tablesJson: RegularFileProperty

  /** Task path recorded in the `@Generated` annotation and header comment; defaults to this task's path. */
  @get:Input
  abstract val generatedBy: Property<String>

  /** Root directory for the generated Java source tree. */
  @get:OutputDirectory
  abstract override val outputDirectory: DirectoryProperty

  init {
    sourceSet.convention("main")
    outputKind.convention(OutputKind.JAVA)
    generatedBy.convention(path)
  }

  @TaskAction
  fun generate() {
    val source = render(tablesJson.get().asFile.readText(), generatedBy.get())

    val packageDir = outputDirectory.dir("ai/docling/core").get().asFile
    packageDir.mkdirs()
    packageDir.resolve("WcWidthTables.java").writeText(source)
  }

  internal companion object {
    private const val MAX_CODE_POINT = 0x10FFFF
    private const val VALUES_PER_LINE = 8

    /** JSON field to Java constant, in rendering order. */
    private val RANGE_TABLES = listOf(
      "control" to "CONTROL",
      "zeroWidth" to "ZERO_WIDTH",
      "wide" to "WIDE",
      "emojiZwj" to "EMOJI_ZWJ",
      "virama" to "VIRAMA",
      "spacingMark" to "SPACING_MARK",
      "vs16NarrowToWide" to "VS16_NARROW_TO_WIDE",
      "vs15WideToNarrow" to "VS15_WIDE_TO_NARROW",
    )

    private val BOUNDS = listOf(
      "regionalIndicatorFirst" to "REGIONAL_INDICATOR_FIRST",
      "regionalIndicatorLast" to "REGIONAL_INDICATOR_LAST",
      "fitzpatrickFirst" to "FITZPATRICK_FIRST",
      "fitzpatrickLast" to "FITZPATRICK_LAST",
    )

    fun render(json: String, generatedBy: String): String {
      val root = try {
        JsonSlurper().parseText(json)
      } catch (e: Exception) {
        throw IllegalArgumentException("WcWidth tables JSON is malformed: ${e.message}", e)
      }

      require(root is Map<*, *>) { "WcWidth tables JSON must be an object" }

      val version = (root["wcwidthVersion"] as? String)?.trim()
      require(!version.isNullOrEmpty()) { "WcWidth tables JSON is missing 'wcwidthVersion'" }
      require(version.none { (it == '"') || (it == '\\') || it.isISOControl() }) {
        "WcWidth tables JSON has invalid characters in 'wcwidthVersion': $version"
      }

      val tables = RANGE_TABLES.map { (field, constant) -> constant to ranges(root, field) }
      val bounds = BOUNDS.map { (field, constant) -> constant to codePoint(root[field], field) }

      return buildString {
        append("package ai.docling.core;\n\n")
        append("@javax.annotation.processing.Generated(value = \"$generatedBy\", comments = \"wcwidth $version\")\n")
        append("final class WcWidthTables {\n")
        append("  // Generated from wcwidth $version by $generatedBy. Do not edit.\n")

        tables.forEach { (constant, values) ->
          append("  static final int[] $constant = {\n")
          values.chunked(VALUES_PER_LINE).forEach { line ->
            append("      ").append(line.joinToString(", ") { "0x" + Integer.toHexString(it).uppercase() }).append(",\n")
          }
          append("  };\n\n")
        }

        bounds.forEach { (constant, value) ->
          append("  static final int $constant = 0x${Integer.toHexString(value).uppercase()};\n")
        }

        append("\n  private WcWidthTables() {\n  }\n")
        append("}\n")
      }
    }

    private fun ranges(root: Map<*, *>, field: String): List<Int> {
      val raw = root[field]
      require(raw is List<*>) { "WcWidth tables JSON is missing array '$field'" }
      require(raw.size % 2 == 0) { "WcWidth tables JSON array '$field' must hold [lo, hi] pairs but has ${raw.size} values" }

      val values = raw.map { codePoint(it, field) }

      val ranges = values.chunked(2)

      for ((lo, hi) in ranges) {
        require(lo <= hi) { "WcWidth tables JSON array '$field' has an inverted range: $lo > $hi" }
      }

      // WcWidth.inRanges is a binary search, which is only correct for ascending ranges that don't overlap.
      ranges.zipWithNext { previous, next ->
        require(next[0] > previous[1]) {
          "WcWidth tables JSON array '$field' must hold ascending, non-overlapping ranges, but [${next[0]}, ${next[1]}] follows [${previous[0]}, ${previous[1]}]"
        }
      }

      return values
    }

    private fun codePoint(raw: Any?, field: String): Int {
      require((raw is Int) && (raw in 0..MAX_CODE_POINT)) {
        "WcWidth tables JSON value for '$field' must be an integer code point in 0..$MAX_CODE_POINT: $raw"
      }

      return raw
    }
  }
}
