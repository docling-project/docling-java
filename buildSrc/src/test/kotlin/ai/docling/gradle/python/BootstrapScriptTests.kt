package ai.docling.gradle.python

import java.io.File
import java.nio.file.Path

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.InstanceOfAssertFactories.STRING
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * Runs `bootstrap.py` with whatever `python3` the machine has; the TestKit tests cover it through uv. The pinned package is a distribution that
 * the test writes into a directory on `PYTHONPATH`, so nothing depends on the packages the host Python has. The tests are skipped without a
 * `python3` (or `python`) that has `importlib.metadata`.
 */
class BootstrapScriptTests {
  private val python = listOf("python3", "python").firstOrNull { isUsable(it) }

  @Test
  fun runsScriptWhenPinsMatch(@TempDir tempDir: Path) {
    val result = run(tempDir, installed = "1.2.3", pins = """{"fake-package": "1.2.3"}""")

    assertThat(result)
      .returns(0, Result::exitCode)
      .extracting(Result::output, STRING)
      .contains("script ran with ['a', 'b']")
  }

  @Test
  fun comparesNormalizedVersions(@TempDir tempDir: Path) {
    val result = run(tempDir, installed = "1.0.0-beta1", pins = """{"Fake_Package": "1.0.0b1"}""")

    assertThat(result)
      .returns(0, Result::exitCode)
      .extracting(Result::output, STRING)
      .contains("script ran")
  }

  @Test
  fun comparesNumericLocalSegmentsAsIntegers(@TempDir tempDir: Path) {
    val result = run(tempDir, installed = "1.0+build.1", pins = """{"fake-package": "1.0+Build-01"}""")

    assertThat(result)
      .returns(0, Result::exitCode)
      .extracting(Result::output, STRING)
      .contains("script ran")
  }

  @Test
  fun failsWhenLocalSegmentsDiffer(@TempDir tempDir: Path) {
    val result = run(tempDir, installed = "1.0+build.1", pins = """{"fake-package": "1.0+build.10"}""")

    assertThat(result)
      .doesNotReturn(0, Result::exitCode)
      .extracting(Result::output, STRING)
      .contains("fake-package: expected 1.0+build.10, found 1.0+build.1")
      .doesNotContain("script ran")
  }

  @Test
  fun failsNamingPackageExpectedAndFoundVersion(@TempDir tempDir: Path) {
    val result = run(tempDir, installed = "1.2.3", pins = """{"fake-package": "0.0.1", "no-such-package-xyz": "1.0"}""")

    assertThat(result)
      .doesNotReturn(0, Result::exitCode)
      .extracting(Result::output, STRING)
      .contains("Pinned package version mismatch")
      .contains("fake-package: expected 0.0.1, found 1.2.3")
      .contains("no-such-package-xyz: expected 1.0, found not installed")
      .doesNotContain("script ran")
  }

  private fun run(tempDir: Path, installed: String, pins: String): Result {
    assumeTrue(python != null, "No python with importlib.metadata on PATH")

    val sitePackages = tempDir.resolve("site").toFile()
    val distInfo = sitePackages.resolve("fake_package-$installed.dist-info").apply { mkdirs() }

    distInfo.resolve("METADATA").writeText("Metadata-Version: 2.1\nName: fake-package\nVersion: $installed\n")

    val bootstrap = tempDir.resolve("bootstrap.py").toFile()
    bootstrap.writeText(BootstrapScriptTests::class.java.classLoader.getResource("ai/docling/gradle/python/bootstrap.py")!!.readText())

    val pinsFile = tempDir.resolve("pins.json").toFile().apply { writeText(pins) }
    val script = tempDir.resolve("gen.py").toFile().apply { writeText("import sys\nprint('script ran with', sys.argv[1:])\n") }

    return execute(listOf(python!!, bootstrap.path, pinsFile.path, script.path, "a", "b"), sitePackages)
  }

  private data class Result(val exitCode: Int, val output: String)

  private companion object {
    fun isUsable(command: String) = runCatching { execute(listOf(command, "-c", "import importlib.metadata"), null).exitCode == 0 }
      .getOrDefault(false)

    fun execute(command: List<String>, pythonPath: File?): Result {
      val builder = ProcessBuilder(command).redirectErrorStream(true)
      val environment = builder.environment()

      environment.keys.removeIf { it.startsWith("PYTHON") }
      pythonPath?.let { environment["PYTHONPATH"] = it.path }

      val process = builder.start()
      val output = process.inputStream.bufferedReader().readText()

      return Result(process.waitFor(), output)
    }
  }
}
