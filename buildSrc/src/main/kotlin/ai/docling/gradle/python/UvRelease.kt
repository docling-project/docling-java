package ai.docling.gradle.python

import java.util.Properties

/**
 * Knows which `uv` release archive to use for a platform and which SHA-256 it must have.
 *
 * The checksums are bundled in `uv-checksums.properties`, keyed by `<uv version>.<target triple>`.
 */
internal object UvRelease {
  /**
   * One `uv` release archive, as named in the GitHub release: `uv-<targetTriple>.<extension>`.
   *
   * @property targetTriple the Rust target triple, such as `aarch64-apple-darwin` or `x86_64-unknown-linux-gnu`
   * @property extension the archive format: `tar.gz`, or `zip` on Windows
   */
  data class UvAsset(val targetTriple: String, val extension: String)

  /** Maps JVM `os.name` and `os.arch` values to the matching `uv` release asset. */
  fun assetFor(osName: String, osArch: String): UvAsset {
    val os = osName.lowercase()
    val arch = osArch.lowercase()
    val cpu = when (arch) {
      "aarch64", "arm64" -> "aarch64"
      "amd64", "x86_64" -> "x86_64"
      else -> throw IllegalStateException("No uv release is known for CPU architecture '$osArch'")
    }

    return when {
      os.contains("mac") -> UvAsset("$cpu-apple-darwin", "tar.gz")
      os.contains("windows") -> UvAsset("$cpu-pc-windows-msvc", "zip")
      os.contains("linux") -> UvAsset("$cpu-unknown-linux-gnu", "tar.gz")
      else -> throw IllegalStateException("No uv release is known for operating system '$osName'")
    }
  }

  /** The expected SHA-256 of the archive for [version] and [targetTriple]. */
  fun sha256(version: String, targetTriple: String): String {
    val checksums = Properties().apply {
      UvRelease::class.java.getResourceAsStream("uv-checksums.properties")
        ?.use { load(it) }
        ?: throw IllegalStateException("Missing resource uv-checksums.properties")
    }

    return checksums.getProperty("$version.$targetTriple")
      ?: throw IllegalStateException(
        "No SHA-256 recorded for uv $version ($targetTriple). Add it to buildSrc/src/main/resources/ai/docling/gradle/python/uv-checksums.properties."
      )
  }
}
