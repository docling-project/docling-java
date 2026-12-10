package ai.docling.gradle.python

import java.io.File
import java.nio.file.Path

import org.assertj.core.api.Assertions.assertThat
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * Runs a real fixture build with the `docling-python-generator` plugin. The first run downloads uv, a CPython and one pure-Python wheel
 * into `buildSrc/build/python-generator-tests`, which later runs reuse, so this needs network access once.
 */
class PythonGeneratorPluginTests {
  @TempDir
  lateinit var projectDir: Path

  private val scratch = File("build/python-generator-tests").absoluteFile

  @BeforeEach
  fun createFixture() {
    // A build cache of its own per test, so results from earlier test runs in the shared TestKit directory can't turn a first run into FROM_CACHE.
    projectDir.resolve("settings.gradle.kts").toFile().writeText(
      """
      rootProject.name = "fixture"
      buildCache { local { directory = file("local-build-cache") } }
      """.trimIndent() + "\n"
    )
    projectDir.resolve("gradle.properties").toFile().writeText(
      """
      org.gradle.caching=true
      uvVersion=0.13.13
      pythonVersion=3.12.16
      doclingServePythonVersion=3.12
      docling.python.cacheDir=${scratch.resolve("uv").invariantSeparatorsPath}
      wcwidthVersion=0.9.5
      """.trimIndent() + "\n"
    )
    projectDir.resolve("src").toFile().mkdirs()
    projectDir.resolve("src/gen.py").toFile().writeText(
      """
      import sys
      from importlib.metadata import version
      import wcwidth

      out = sys.argv[1]
      with open(out, "w", encoding="utf-8") as f:
          f.write(f"wcwidth={version('wcwidth')} width={wcwidth.wcwidth(chr(0x4E2D))} extra={sys.argv[2]}\n")
      """.trimIndent() + "\n"
    )
    projectDir.resolve("build.gradle.kts").toFile().writeText(
      """
      plugins { id("docling-python-generator") }

      tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generate") {
        script = layout.projectDirectory.file("src/gen.py")
        packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
        arguments.addAll("{out}/result.txt", "hello")
        outputDirectory = layout.buildDirectory.dir("generated/python")
      }
      """.trimIndent() + "\n"
    )
  }

  @Test
  fun generatesThenReusesUpToDateOutputsBuildCacheAndConfigurationCache() {
    val first = run("generate", "--configuration-cache")

    assertThat(first.task(":generate")!!.outcome).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result()).isEqualTo("wcwidth=0.9.5 width=2 extra=hello")

    val second = run("generate", "--configuration-cache")

    assertThat(second.task(":generate")!!.outcome).isEqualTo(TaskOutcome.UP_TO_DATE)
    assertThat(second.output).contains("Reusing configuration cache")

    projectDir.resolve("build").toFile().deleteRecursively()

    val third = run("generate", "--configuration-cache")

    assertThat(third.task(":generate")!!.outcome).isEqualTo(TaskOutcome.FROM_CACHE)
    assertThat(result()).isEqualTo("wcwidth=0.9.5 width=2 extra=hello")
  }

  @Test
  fun addsAScriptsDirectorySetToEverySourceSet() {
    projectDir.resolve("src/main/scripts/sub").toFile().mkdirs()
    projectDir.resolve("src/main/scripts/sub/gen.py").toFile().writeText("print('main')\n")
    projectDir.resolve("src/test/scripts").toFile().mkdirs()
    projectDir.resolve("src/test/scripts/other.py").toFile().writeText("print('test')\n")
    projectDir.resolve("build.gradle.kts").toFile().writeText(
      """
      import ai.docling.gradle.python.pythonScripts

      plugins {
        java
        id("docling-python-generator")
      }

      tasks.register("printScripts") {
        val main = sourceSets.main.map { it.pythonScripts.files.map { f -> f.name } }
        val test = sourceSets.test.map { it.pythonScripts.files.map { f -> f.name } }

        doLast { println("scripts main=${'$'}{main.get()} test=${'$'}{test.get()}") }
      }
      """.trimIndent() + "\n"
    )

    assertThat(run("printScripts").output).contains("scripts main=[gen.py] test=[other.py]")
  }

  @Test
  fun resolvesTheScriptFromTheNamedSourceSet() {
    projectDir.resolve("src/test/scripts").toFile().mkdirs()
    projectDir.resolve("src/test/scripts/gen.py").toFile().writeText(projectDir.resolve("src/gen.py").toFile().readText())
    projectDir.resolve("build.gradle.kts").toFile().writeText(
      """
      plugins {
        java
        id("docling-python-generator")
      }

      tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generate") {
        scriptSourceSet = "test"
        scriptName = "gen.py"
        packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
        arguments.addAll("{out}/result.txt", "hello")
        outputDirectory = layout.buildDirectory.dir("generated/python")
      }
      """.trimIndent() + "\n"
    )

    assertThat(run("generate").task(":generate")!!.outcome).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result()).isEqualTo("wcwidth=0.9.5 width=2 extra=hello")
  }

  @Test
  fun wiresTheOutputIntoTheNamedSourceSetAndItsProcessingTask() {
    projectDir.resolve("build.gradle.kts").toFile().writeText(
      """
      plugins {
        java
        id("docling-python-generator")
      }

      tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generate") {
        scriptName = "gen.py"
        outputSourceSet = "test"
        packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
        arguments.addAll("{out}/result.txt", "hello")
        outputDirectory = layout.buildDirectory.dir("generated/python")
      }
      """.trimIndent() + "\n"
    )
    projectDir.resolve("src/main/scripts").toFile().mkdirs()
    projectDir.resolve("src/main/scripts/gen.py").toFile().writeText(projectDir.resolve("src/gen.py").toFile().readText())

    val build = run("processTestResources")

    assertThat(build.task(":generate")!!.outcome).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(projectDir.resolve("build/resources/test/result.txt")).exists()
  }

  @Test
  fun rerunsWhenAPinChangesAndStaleOutputIsRemoved() {
    run("generate")
    projectDir.resolve("build/generated/python/stale.txt").toFile().writeText("stale")

    val changed = run("generate", "-PwcwidthVersion=0.9.4", "--rerun")

    assertThat(changed.task(":generate")!!.outcome).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result()).startsWith("wcwidth=0.9.4")
    assertThat(projectDir.resolve("build/generated/python/stale.txt")).doesNotExist()
  }

  @Test
  fun failsWhenPythonMinorDiffersFromDoclingServe() {
    val result = runAndFail("generate", "-PdoclingServePythonVersion=3.13")

    assertThat(result.output).contains("'pythonVersion' (3.12.16) is not a 3.13 release")
  }

  @Test
  fun failsWhenTheGeneratedPropertiesDisagreeOnTheMinor() {
    // As the weekly refresh leaves gradle.properties when Docling Serve moves to a new Python minor but the patch was not regenerated.
    val properties = projectDir.resolve("gradle.properties").toFile()
    properties.writeText(properties.readText().replace("doclingServePythonVersion=3.12", "doclingServePythonVersion=3.13"))

    val result = runAndFail("generate")

    assertThat(result.output)
      .contains("'pythonVersion' (3.12.16) is not a 3.13 release")
      .contains("refreshDoclingServeVersions")
  }

  @Test
  fun acceptsAPatchOfTheGeneratedMinor() {
    val properties = projectDir.resolve("gradle.properties").toFile()
    properties.writeText(properties.readText().replace("pythonVersion=3.12.16", "pythonVersion=3.12.15"))

    assertThat(run("generate").task(":generate")!!.outcome).isEqualTo(TaskOutcome.SUCCESS)
  }

  @Test
  fun failsWhenPythonVersionIsNotGenerated() {
    val properties = projectDir.resolve("gradle.properties").toFile()
    properties.writeText(properties.readText().replace("pythonVersion=3.12.16\n", ""))

    val result = runAndFail("generate")

    assertThat(result.output)
      .contains("property 'pythonVersion' doesn't have a configured value")
  }

  @Test
  fun reportsScriptFailureWithItsErrorOutput() {
    projectDir.resolve("src/gen.py").toFile().writeText("raise SystemExit('boom from script')\n")

    val result = runAndFail("generate")

    assertThat(result.output).contains("Python generator 'gen.py' failed with exit code 1").contains("boom from script")
  }

  @Test
  fun dropsPythonAndUvEnvironmentOverrides() {
    projectDir.resolve("src/gen.py").toFile().writeText(
      """
      import os, sys
      with open(sys.argv[1], "w") as f:
          f.write(",".join(sorted(k for k in os.environ if k in ("PYTHONPATH", "UV_PYTHON", "UV_INDEX_URL", "UV_CACHE_DIR"))))
      """.trimIndent() + "\n"
    )
    projectDir.resolve("build.gradle.kts").toFile().appendText(
      """

      tasks.named<ai.docling.gradle.python.RunPythonGenerator>("generate") {
        packages.empty()
        arguments.set(listOf("{out}/result.txt"))
      }
      """.trimIndent()
    )

    val build = runner("generate").withEnvironment(System.getenv() + mapOf("PYTHONPATH" to "/nowhere", "UV_PYTHON" to "/usr/bin/python3", "UV_INDEX_URL" to "https://pypi.org/simple")).build()

    assertThat(build.task(":generate")!!.outcome).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result()).isEqualTo("UV_CACHE_DIR,UV_INDEX_URL")
  }

  @Test
  fun cleanPythonCacheDeletesTheCacheRoot() {
    val cache = projectDir.resolve("cache").toFile().apply { resolve("0.13.13").mkdirs() }

    projectDir.resolve("gradle.properties").toFile().appendText("docling.python.cacheDir=${cache.invariantSeparatorsPath}\n")
    run("cleanPythonCache")

    assertThat(cache.resolve("0.13.13")).doesNotExist()
  }

  private fun result() = projectDir.resolve("build/generated/python/result.txt").toFile().readText().trim()

  private fun runner(vararg args: String) = GradleRunner.create()
    .withProjectDir(projectDir.toFile())
    .withTestKitDir(scratch.resolve("testkit"))
    .withPluginClasspath()
    .withArguments(*args, "--stacktrace")

  private fun run(vararg args: String): BuildResult = runner(*args).build()

  private fun runAndFail(vararg args: String): BuildResult = runner(*args).buildAndFail()
}
