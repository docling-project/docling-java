package ai.docling.gradle.python

import java.io.File
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Properties

import org.gradle.api.GradleException

/**
 * Knows which `uv` release archive to use for a platform and which SHA-256 it must have.
 *
 * The checksums are bundled in `uv-checksums.properties`, keyed by `<uv version>.<target triple>`.
 *
 * The supported platforms must match `PythonDownloads.REQUIRED_PLATFORMS` in `docling-version-tests`, which picks the newest Python patch release
 * that uv can download on every one of them. Change both together.
 */
internal object UvRelease {
  /**
   * One `uv` release archive, as named in the GitHub release: `uv-<targetTriple>.<extension>`.
   *
   * @property targetTriple the Rust target triple, such as `aarch64-apple-darwin` or `x86_64-unknown-linux-gnu`
   * @property extension the archive format: `tar.gz`, or `zip` on Windows
   */
  data class UvAsset(val targetTriple: String, val extension: String)

  /**
   * The platform Gradle runs on.
   *
   * @property osName the JVM `os.name`
   * @property osArch the JVM `os.arch`
   * @property isMusl whether this is a Linux with the musl C library (such as Alpine), where the glibc build of uv can't start
   */
  data class HostPlatform(val osName: String, val osArch: String, val isMusl: Boolean) {
    override fun toString() = if (isMusl) "$osName $osArch (musl)" else "$osName $osArch"

    companion object {
      fun current(): HostPlatform {
        val osName = System.getProperty("os.name")
        val isLinux = osName.lowercase().contains("linux")

        return HostPlatform(osName, System.getProperty("os.arch"), isLinux && hasMuslLoader(File("/lib")))
      }

      internal fun hasMuslLoader(libDirectory: File) = libDirectory.listFiles { file -> file.name.startsWith("ld-musl-") }
        ?.isNotEmpty()
        ?: false
    }
  }

  /** Maps a platform to the matching `uv` release asset, or `null` when the build doesn't support it. */
  fun assetFor(platform: HostPlatform): UvAsset? {
    val os = platform.osName.lowercase()
    val cpu = when (platform.osArch.lowercase()) {
      "aarch64", "arm64" -> "aarch64"
      "amd64", "x86_64" -> "x86_64"
      else -> null
    }

    return cpu?.let {
      when {
        os.contains("mac") -> UvAsset("$it-apple-darwin", "tar.gz")
        os.contains("windows") -> UvAsset("$it-pc-windows-msvc", "zip")
        os.contains("linux") && !platform.isMusl -> UvAsset("$it-unknown-linux-gnu", "tar.gz")
        else -> null
      }
    }
  }

  /** Explains that [platform] has no `uv` release the build can use. */
  fun unsupportedPlatformMessage(platform: String) =
    "The build-time Python generators can't run on $platform: they support macOS, Windows and glibc-based Linux on x86_64 and aarch64. " +
      "Build on a supported platform."

  /** The expected SHA-256 of the archive for [version] and [targetTriple], or `null` when none is recorded. */
  fun sha256(version: String, targetTriple: String): String? = checksums().getProperty("$version.$targetTriple")

  /** The target triples that have a SHA-256 recorded for [version]. */
  fun targetTriplesWithChecksum(version: String): Set<String> = checksums().stringPropertyNames()
    .filter { it.startsWith("$version.") }
    .map { it.removePrefix("$version.") }
    .toSet()

  /** Explains that no SHA-256 is recorded for [version] and [targetTriple]. */
  fun missingChecksumMessage(version: String, targetTriple: String) =
    "No SHA-256 recorded for uv $version ($targetTriple). Add it to buildSrc/src/main/resources/ai/docling/gradle/python/uv-checksums.properties."

  /** Fails unless [file] has the SHA-256 [expected]. */
  fun verifySha256(file: File, expected: String) {
    val digest = MessageDigest.getInstance("SHA-256")

    DigestInputStream(file.inputStream(), digest).use { it.transferTo(OutputStream.nullOutputStream()) }

    val actual = HexFormat.of().formatHex(digest.digest())

    if (!actual.equals(expected, ignoreCase = true)) {
      throw GradleException("SHA-256 mismatch for ${file.name}: expected $expected, found $actual")
    }
  }

  private fun checksums() = Properties().apply {
    UvRelease::class.java.getResourceAsStream("uv-checksums.properties")
      ?.use { load(it) }
      ?: throw IllegalStateException("Missing resource uv-checksums.properties")
  }
}
