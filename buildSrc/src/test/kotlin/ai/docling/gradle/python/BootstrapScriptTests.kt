package ai.docling.gradle.python

import java.nio.file.Path

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** Runs `bootstrap.py` with whatever `python3` the machine has; the TestKit tests cover it through uv. */
class BootstrapScriptTests {
  private val python = listOf("python3", "python").firstOrNull { runCatching { ProcessBuilder(it, "--version").start().waitFor() == 0 }.getOrDefault(false) }

  @Test
  fun runsScriptWhenPinsMatch(@TempDir tempDir: Path) {
    val result = run(tempDir, """{"pip": "${installedVersion("pip")}"}""")

    assertThat(result.exitCode).isZero()
    assertThat(result.output).contains("script ran with ['a', 'b']")
  }

  @Test
  fun failsNamingPackageExpectedAndFoundVersion(@TempDir tempDir: Path) {
    val installed = installedVersion("pip")
    val result = run(tempDir, """{"pip": "0.0.1", "no-such-package-xyz": "1.0"}""")

    assertThat(result.exitCode).isNotZero()
    assertThat(result.output)
      .contains("Pinned package version mismatch")
      .contains("pip: expected 0.0.1, found $installed")
      .contains("no-such-package-xyz: expected 1.0, found not installed")
      .doesNotContain("script ran")
  }

  private fun installedVersion(name: String): String =
    execute(listOf(python!!, "-c", "from importlib.metadata import version; print(version('$name'))")).output.trim()

  private fun run(tempDir: Path, pins: String): Result {
    assumeTrue(python != null, "No python on PATH")

    val bootstrap = tempDir.resolve("bootstrap.py").toFile()
    bootstrap.writeText(BootstrapScriptTests::class.java.classLoader.getResource("ai/docling/gradle/python/bootstrap.py")!!.readText())

    val pinsFile = tempDir.resolve("pins.json").toFile().apply { writeText(pins) }
    val script = tempDir.resolve("gen.py").toFile().apply { writeText("import sys\nprint('script ran with', sys.argv[1:])\n") }

    return execute(listOf(python!!, bootstrap.path, pinsFile.path, script.path, "a", "b"))
  }

  private data class Result(val exitCode: Int, val output: String)

  private fun execute(command: List<String>): Result {
    val process = ProcessBuilder(command).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().readText()

    return Result(process.waitFor(), output)
  }
}
