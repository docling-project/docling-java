package ai.docling.gradle.python

import java.nio.file.Path

import ai.docling.gradle.python.UvRelease.HostPlatform

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.gradle.api.GradleException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class UvReleaseTests {
  /** The `uv` version of `gradle/libs.versions.toml`, passed in by `buildSrc/build.gradle.kts`. */
  private val uvVersion = System.getProperty("uvVersion")

  @ParameterizedTest
  @CsvSource(
    "Mac OS X,aarch64,aarch64-apple-darwin,tar.gz",
    "Mac OS X,x86_64,x86_64-apple-darwin,tar.gz",
    "Linux,amd64,x86_64-unknown-linux-gnu,tar.gz",
    "Linux,aarch64,aarch64-unknown-linux-gnu,tar.gz",
    "Windows 11,amd64,x86_64-pc-windows-msvc,zip",
    "Windows 11,aarch64,aarch64-pc-windows-msvc,zip",
  )
  fun mapsPlatformsToAssets(osName: String, osArch: String, targetTriple: String, extension: String) {
    assertThat(UvRelease.assetFor(HostPlatform(osName, osArch, false))).isEqualTo(UvRelease.UvAsset(targetTriple, extension))
  }

  @ParameterizedTest
  @CsvSource(
    "Plan 9,amd64,false",
    "FreeBSD,amd64,false",
    "Linux,riscv64,false",
    "Linux,ppc64le,false",
    "Linux,s390x,false",
    "Linux,amd64,true",
  )
  fun hasNoAssetForUnsupportedPlatforms(osName: String, osArch: String, isMusl: Boolean) {
    assertThat(UvRelease.assetFor(HostPlatform(osName, osArch, isMusl))).isNull()
  }

  @Test
  fun namesThePlatformWhenUnsupported() {
    assertThat(UvRelease.unsupportedPlatformMessage(HostPlatform("Linux", "amd64", true).toString()))
      .contains("Linux amd64 (musl)")
      .contains("glibc-based Linux")
  }

  @Test
  fun detectsMuslFromTheLoaderTheProcessUses() {
    val alpine = """
      7f3a1c000000-7f3a1c014000 r--p 00000000 08:01 1234 /usr/lib/jvm/java-21-openjdk/lib/server/libjvm.so
      7f3a1d000000-7f3a1d04c000 r-xp 00000000 08:01 5678 /lib/ld-musl-x86_64.so.1
    """.trimIndent()

    // A glibc host with Debian's musl package installed: the loader exists on disk, but the JVM uses glibc
    val debianWithMuslInstalled = """
      7f3a1c000000-7f3a1c014000 r--p 00000000 08:01 1234 /usr/lib/x86_64-linux-gnu/libc.so.6
      7f3a1d000000-7f3a1d02a000 r-xp 00000000 08:01 5678 /usr/lib/x86_64-linux-gnu/ld-linux-x86-64.so.2
    """.trimIndent()

    assertThat(MuslLibc.usesMusl(alpine.lineSequence())).isTrue()
    assertThat(MuslLibc.usesMusl(debianWithMuslInstalled.lineSequence())).isFalse()
    assertThat(MuslLibc.usesMusl(emptySequence())).isFalse()
  }

  @Test
  fun hasAChecksumForEveryPlatformOfTheCatalogUvVersion() {
    val supportedTriples = listOf("Mac OS X", "Linux", "Windows 11").flatMap { os ->
      listOf("x86_64", "aarch64").mapNotNull { arch -> UvRelease.assetFor(HostPlatform(os, arch, false))?.targetTriple }
    }

    assertThat(uvVersion).isNotBlank()
    assertThat(UvRelease.targetTriplesWithChecksum(uvVersion))
      .containsExactlyInAnyOrderElementsOf(supportedTriples)
    assertThat(supportedTriples.map { UvRelease.sha256(uvVersion, it) })
      .hasSize(6)
      .allSatisfy { assertThat(it).matches("[0-9a-f]{64}") }
  }

  @Test
  fun explainsMissingChecksum() {
    assertThat(UvRelease.sha256("9.9.9", "aarch64-apple-darwin")).isNull()
    assertThat(UvRelease.missingChecksumMessage("9.9.9", "aarch64-apple-darwin"))
      .contains("No SHA-256 recorded for uv 9.9.9 (aarch64-apple-darwin)")
      .contains("uv-checksums.properties")
  }

  @Test
  fun verifiesTheSha256(@TempDir tempDir: Path) {
    val file = tempDir.resolve("uv.tar.gz").toFile().apply { writeText("abc") }
    val sha256OfAbc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    UvRelease.verifySha256(file, sha256OfAbc.uppercase())

    assertThatThrownBy { UvRelease.verifySha256(file, "0".repeat(64)) }
      .isInstanceOf(GradleException::class.java)
      .hasMessageContaining("SHA-256 mismatch for uv.tar.gz")
      .hasMessageContaining("found $sha256OfAbc")
  }
}
