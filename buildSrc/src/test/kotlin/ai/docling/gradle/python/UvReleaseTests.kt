package ai.docling.gradle.python

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class UvReleaseTests {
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
    assertThat(UvRelease.assetFor(osName, osArch)).isEqualTo(UvRelease.UvAsset(targetTriple, extension))
  }

  @Test
  fun rejectsUnknownPlatforms() {
    assertThatThrownBy { UvRelease.assetFor("Plan 9", "amd64") }.hasMessageContaining("operating system")
    assertThatThrownBy { UvRelease.assetFor("Linux", "riscv64") }.hasMessageContaining("architecture")
  }

  @ParameterizedTest
  @CsvSource(
    "aarch64-apple-darwin",
    "x86_64-apple-darwin",
    "x86_64-unknown-linux-gnu",
    "aarch64-unknown-linux-gnu",
    "x86_64-pc-windows-msvc",
    "aarch64-pc-windows-msvc",
  )
  fun hasChecksumForEveryPlatform(targetTriple: String) {
    assertThat(UvRelease.sha256("0.13.13", targetTriple)).matches("[0-9a-f]{64}")
  }

  @Test
  fun explainsMissingChecksum() {
    assertThatThrownBy { UvRelease.sha256("9.9.9", "aarch64-apple-darwin") }
      .hasMessageContaining("No SHA-256 recorded for uv 9.9.9")
      .hasMessageContaining("uv-checksums.properties")
  }
}
