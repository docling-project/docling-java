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

  /** The `uv` version of `gradle/libs.versions.toml`, passed in by `buildSrc/build.gradle.kts`. */
  private val uvVersion = System.getProperty("uvVersion")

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
      uvVersion=$uvVersion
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

      out = sys.argv[-1]
      with open(out, "w", encoding="utf-8") as f:
          f.write(f"wcwidth={version('wcwidth')} width={wcwidth.wcwidth(chr(0x4E2D))} extra={sys.argv[1]}\n")
      """.trimIndent() + "\n"
    )
    projectDir.resolve("build.gradle.kts").toFile().writeText(
      """
      plugins { id("docling-python-generator") }

      tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generate") {
        script = layout.projectDirectory.file("src/gen.py")
        packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
        arguments.add("hello")
        outputPath = "result.txt"
        outputDirectory = layout.buildDirectory.dir("generated/python")
      }
      """.trimIndent() + "\n"
    )
  }

  @Test
  fun generatesThenReusesUpToDateOutputsBuildCacheAndConfigurationCache() {
    assertThat(outcome(run("generate", "--configuration-cache"))).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result()).isEqualTo("wcwidth=0.9.5 width=2 extra=hello")

    assertThat(run("generate", "--configuration-cache"))
      .returns(TaskOutcome.UP_TO_DATE, ::outcome)
      .extracting(BuildResult::getOutput)
      .asString()
      .contains("Reusing configuration cache")

    projectDir.resolve("build").toFile().deleteRecursively()

    assertThat(outcome(run("generate", "--configuration-cache"))).isEqualTo(TaskOutcome.FROM_CACHE)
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
  fun findsTheScriptsByExtensionNameWhenAnotherDirectorySetWasAddedFirst() {
    // As the Kotlin plugin does with its `kotlin` directory set, registered before this plugin is applied.
    projectDir.resolve("src/main/scripts").toFile().mkdirs()
    projectDir.resolve("src/main/scripts/gen.py").toFile().writeText("print('main')\n")
    projectDir.resolve("build.gradle.kts").toFile().writeText(
      """
      import ai.docling.gradle.python.pythonScripts

      plugins {
        java
        id("docling-python-generator") apply false
      }

      sourceSets.all { extensions.add(SourceDirectorySet::class.java, "other", objects.sourceDirectorySet("other", "other").apply { srcDir("src/other") }) }

      apply(plugin = "docling-python-generator")

      tasks.register("printScripts") {
        val main = sourceSets.main.map { it.pythonScripts.files.map { f -> f.name } }

        doLast { println("scripts main=${'$'}{main.get()}") }
      }
      """.trimIndent() + "\n"
    )

    assertThat(run("printScripts").output).contains("scripts main=[gen.py]")
  }

  @Test
  fun resolvesTheScriptFromTheOutputSourceSet() {
    projectDir.resolve("src/test/scripts").toFile().mkdirs()
    projectDir.resolve("src/test/scripts/gen.py").toFile().writeText(projectDir.resolve("src/gen.py").toFile().readText())
    projectDir.resolve("build.gradle.kts").toFile().writeText(
      """
      plugins {
        java
        id("docling-python-generator")
      }

      tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generate") {
        sourceSet = "test"
        scriptName = "gen.py"
        packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
        arguments.add("hello")
        outputPath = "result.txt"
        outputDirectory = layout.buildDirectory.dir("generated/python")
      }
      """.trimIndent() + "\n"
    )

    assertThat(outcome(run("generate"))).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result()).isEqualTo("wcwidth=0.9.5 width=2 extra=hello")
  }

  @Test
  fun namesTheScriptSourceSetAndDirectoriesWhenTheScriptIsMissing() {
    projectDir.resolve("src/main/scripts").toFile().mkdirs()
    projectDir.resolve("src/main/scripts/gen.py").toFile().writeText("print('main')\n")
    projectDir.resolve("build.gradle.kts").toFile().writeText(
      """
      plugins {
        java
        id("docling-python-generator")
      }

      tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generate") {
        scriptName = "*.py"
        outputPath = "result.txt"
        outputDirectory = layout.buildDirectory.dir("generated/python")
      }
      """.trimIndent() + "\n"
    )

    assertThat(runAndFail("generate").output)
      .contains("Generator script '*.py' not found in the scripts of source set 'main'")
      .contains("src${File.separator}main${File.separator}scripts")
  }

  @Test
  fun wiresTheOutputAndTheScriptIntoTheNamedSourceSet() {
    projectDir.resolve("build.gradle.kts").toFile().writeText(
      """
      plugins {
        java
        id("docling-python-generator")
      }

      tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generate") {
        scriptName = "gen.py"
        sourceSet = "test"
        packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
        arguments.add("hello")
        outputPath = "result.txt"
        outputDirectory = layout.buildDirectory.dir("generated/python")
      }
      """.trimIndent() + "\n"
    )
    projectDir.resolve("src/test/scripts").toFile().mkdirs()
    projectDir.resolve("src/test/scripts/gen.py").toFile().writeText(projectDir.resolve("src/gen.py").toFile().readText())

    assertThat(outcome(run("processTestResources"))).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(projectDir.resolve("build/resources/test/result.txt")).exists()
  }

  @Test
  fun exposesTheOutputFileWithItsTaskDependency() {
    projectDir.resolve("build.gradle.kts").toFile().appendText(
      """

      val generate = tasks.named<ai.docling.gradle.python.RunPythonGenerator>("generate")

      tasks.register("consume") {
        val input = generate.flatMap { it.outputFile }

        inputs.file(input)
        doLast { println("consumed " + input.get().asFile.readText().trim()) }
      }
      """.trimIndent() + "\n"
    )

    assertThat(run("consume"))
      .returns(TaskOutcome.SUCCESS, ::outcome)
      .extracting(BuildResult::getOutput)
      .asString()
      .contains("consumed wcwidth=0.9.5 width=2 extra=hello")
  }

  @Test
  fun writesADirectoryOfFilesWithInputsAndSeveralPins() {
    // The pattern for many outputs, such as golden files: outputPath names a directory that the script creates.
    projectDir.resolve("data").toFile().mkdirs()
    projectDir.resolve("data/a.txt").toFile().writeText("alpha\n")
    projectDir.resolve("data/b.txt").toFile().writeText("beta\n")
    projectDir.resolve("src/gen.py").toFile().writeText(
      """
      import argparse, os
      from importlib.metadata import version

      parser = argparse.ArgumentParser()
      parser.add_argument("--data", required=True)
      parser.add_argument("--output", required=True)
      args = parser.parse_args()

      os.makedirs(args.output)
      for name in sorted(os.listdir(args.data)):
          with open(os.path.join(args.data, name), encoding="utf-8") as source, open(os.path.join(args.output, name + ".out"), "w", encoding="utf-8") as target:
              target.write(source.read().strip().upper() + " " + version("wcwidth") + " " + version("tabulate") + "\n")
      """.trimIndent() + "\n"
    )
    projectDir.resolve("build.gradle.kts").toFile().writeText(
      """
      plugins { id("docling-python-generator") }

      tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generate") {
        script = layout.projectDirectory.file("src/gen.py")
        packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
        packages.put("tabulate", "0.9.0")
        inputFiles.from(layout.projectDirectory.dir("data"))
        arguments.addAll("--data", layout.projectDirectory.dir("data").asFile.absolutePath)
        outputPath = "golden"
        outputDirectory = layout.buildDirectory.dir("generated/python")
      }
      """.trimIndent() + "\n"
    )

    assertThat(outcome(run("generate"))).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(projectDir.resolve("build/generated/python/golden/a.txt.out")).hasContent("ALPHA 0.9.5 0.9.0")
    assertThat(projectDir.resolve("build/generated/python/golden/b.txt.out")).hasContent("BETA 0.9.5 0.9.0")

    // Changing an input file reruns the task
    projectDir.resolve("data/b.txt").toFile().writeText("gamma\n")

    assertThat(outcome(run("generate"))).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(projectDir.resolve("build/generated/python/golden/b.txt.out")).hasContent("GAMMA 0.9.5 0.9.0")
  }

  @Test
  fun rerunsWhenAPinChanges() {
    run("generate")

    assertThat(outcome(run("generate", "-PwcwidthVersion=0.9.4"))).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result()).startsWith("wcwidth=0.9.4")
  }

  @Test
  fun removesTheOutputOfThePreviousRun() {
    // Gradle deletes the recorded outputs of the previous execution, so a renamed output leaves nothing stale behind.
    run("generate")
    projectDir.resolve("build.gradle.kts").toFile().appendText(
      """

      tasks.named<ai.docling.gradle.python.RunPythonGenerator>("generate") { outputPath = "renamed/result.txt" }
      """.trimIndent() + "\n"
    )

    assertThat(outcome(run("generate"))).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(projectDir.resolve("build/generated/python/renamed/result.txt")).exists()
    assertThat(projectDir.resolve("build/generated/python/result.txt")).doesNotExist()
  }

  @Test
  fun failsWhenPythonMinorDiffersFromDoclingServe() {
    assertThat(runAndFail("generate", "-PdoclingServePythonVersion=3.13").output)
      .contains("'pythonVersion' (3.12.16) is not a 3.13 release")
      .contains("refreshDoclingServeVersions -PdoclingServePythonVersion=3.12")
  }

  @Test
  fun failsWhenTheGeneratedPropertiesDisagreeOnTheMinor() {
    // As the weekly refresh leaves gradle.properties when Docling Serve moves to a new Python minor but the patch was not regenerated.
    replaceInProperties("doclingServePythonVersion=3.12", "doclingServePythonVersion=3.13")

    assertThat(runAndFail("generate").output)
      .contains("'pythonVersion' (3.12.16) is not a 3.13 release")
      .contains("refreshDoclingServeVersions -PdoclingServePythonVersion=3.12")

    // The suggested override lets the build run, as the refresh task needs it to
    assertThat(outcome(run("generate", "-PdoclingServePythonVersion=3.12"))).isEqualTo(TaskOutcome.SUCCESS)
  }

  @Test
  fun acceptsAPatchOfTheGeneratedMinor() {
    replaceInProperties("pythonVersion=3.12.16", "pythonVersion=3.12.15")

    assertThat(outcome(run("generate"))).isEqualTo(TaskOutcome.SUCCESS)
  }

  @Test
  fun failsWhenPythonVersionIsNotGenerated() {
    replaceInProperties("pythonVersion=3.12.16\n", "")

    assertThat(runAndFail("generate").output)
      .contains("Gradle property 'pythonVersion' is missing")
      .contains("refreshDoclingServeVersions -PpythonVersion=")

    // The suggested override lets the build run, as the refresh task needs it to
    assertThat(outcome(run("generate", "-PpythonVersion=3.12.16"))).isEqualTo(TaskOutcome.SUCCESS)
  }

  @Test
  fun failsWhenAPackageVersionIsNotGenerated() {
    replaceInProperties("wcwidthVersion=0.9.5\n", "")

    assertThat(runAndFail("generate").output).contains("'packages'")
    assertThat(outcome(run("generate", "-PwcwidthVersion=0.9.5"))).isEqualTo(TaskOutcome.SUCCESS)
  }

  @Test
  fun rejectsAnOutputPathOutsideTheOutputDirectory() {
    projectDir.resolve("build.gradle.kts").toFile().appendText(
      """

      tasks.named<ai.docling.gradle.python.RunPythonGenerator>("generate") { outputPath = "../escaped.txt" }
      """.trimIndent() + "\n"
    )

    assertThat(runAndFail("generate").output).contains("outputPath '../escaped.txt' must stay inside the output directory")
  }

  @Test
  fun rejectsAnInvalidPackageName() {
    projectDir.resolve("build.gradle.kts").toFile().appendText(
      """

      tasks.named<ai.docling.gradle.python.RunPythonGenerator>("generate") { packages.put("--index-url=x", "1.0") }
      """.trimIndent() + "\n"
    )

    assertThat(runAndFail("generate").output).contains("Invalid Python package name: '--index-url=x'")
  }

  @Test
  fun reportsScriptFailureWithItsErrorOutput() {
    projectDir.resolve("src/gen.py").toFile().writeText("raise SystemExit('boom from script')\n")

    assertThat(runAndFail("generate").output)
      .contains("Python generator 'gen.py' failed with exit code 1")
      .contains("boom from script")
  }

  @Test
  fun resolvesUvOnlyWhenAGeneratorRuns() {
    // 0.13.12 is a real uv release without a row in uv-checksums.properties: configuring the build and running other tasks still works.
    projectDir.resolve("build.gradle.kts").toFile().appendText("\ntasks.register(\"hello\") { doLast { println(\"hello ran\") } }\n")
    replaceInProperties("uvVersion=$uvVersion", "uvVersion=0.13.12")

    assertThat(run("hello", "--configuration-cache").output).contains("hello ran")
    assertThat(runAndFail("generate").output).contains("No SHA-256 recorded for uv 0.13.12")
  }

  @Test
  fun dropsGitHubTokensAndPythonOverridesAndPreservesOfflineMode() {
    projectDir.resolve("src/gen.py").toFile().writeText(
      """
      import os, sys
      with open(sys.argv[-1], "w") as f:
          names = {"GITHUB_TOKEN", "GH_TOKEN", "PYTHONPATH", "UV_PYTHON", "UV_INDEX_URL",
                   "UV_CACHE_DIR", "UV_OFFLINE", "CONDA_PREFIX", "VIRTUAL_ENV"}
          f.write(",".join(sorted(names.intersection(os.environ))))
      """.trimIndent() + "\n"
    )
    projectDir.resolve("build.gradle.kts").toFile().appendText(
      """

      tasks.named<ai.docling.gradle.python.RunPythonGenerator>("generate") {
        packages.empty()
      }
      """.trimIndent()
    )

    val environment = System.getenv() - "UV_OFFLINE" + mapOf(
      "GITHUB_TOKEN" to "unused-test-value",
      "GH_TOKEN" to "unused-test-value",
      "PYTHONPATH" to "/nowhere",
      "UV_PYTHON" to "/usr/bin/python3",
      "UV_INDEX_URL" to "https://pypi.org/simple",
      "CONDA_PREFIX" to "/opt/conda/envs/host",
      "VIRTUAL_ENV" to "/tmp/host-venv",
    )

    assertThat(outcome(runner("generate").withEnvironment(environment).build())).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result()).isEqualTo("UV_CACHE_DIR,UV_INDEX_URL")

    // Online first, so the offline run finds uv and the Python in the caches.
    assertThat(outcome(runner("generate", "--offline", "--rerun").withEnvironment(environment).build())).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result()).isEqualTo("UV_CACHE_DIR,UV_INDEX_URL,UV_OFFLINE")
  }

  @Test
  fun keepsTheUserSiteDirectoryOutEvenWithoutPinnedPackages() {
    // Without --with pins uv runs the managed interpreter directly, not an ephemeral venv, so only PYTHONNOUSERSITE keeps the user site out.
    projectDir.resolve("src/gen.py").toFile().writeText(
      """
      import site, sys
      with open(sys.argv[-1], "w") as f:
          f.write(f"{sys.flags.no_user_site},{site.ENABLE_USER_SITE}")
      """.trimIndent() + "\n"
    )
    projectDir.resolve("build.gradle.kts").toFile().appendText(
      """

      tasks.named<ai.docling.gradle.python.RunPythonGenerator>("generate") {
        packages.empty()
      }
      """.trimIndent()
    )

    val environment = System.getenv() + ("PYTHONNOUSERSITE" to "")

    assertThat(outcome(runner("generate").withEnvironment(environment).build())).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result()).isEqualTo("1,False")
  }

  @Test
  fun cleanPythonCacheDeletesTheCacheRoot() {
    val cache = projectDir.resolve("cache").toFile().apply { resolve(uvVersion).mkdirs() }

    projectDir.resolve("gradle.properties").toFile().appendText("docling.python.cacheDir=${cache.invariantSeparatorsPath}\n")
    run("cleanPythonCache")

    assertThat(cache.resolve(uvVersion)).doesNotExist()
  }

  private fun outcome(build: BuildResult) = build.task(":generate")?.outcome

  private fun result() = projectDir.resolve("build/generated/python/result.txt").toFile().readText().trim()

  private fun replaceInProperties(old: String, new: String) {
    val properties = projectDir.resolve("gradle.properties").toFile()

    properties.writeText(properties.readText().replace(old, new))
  }

  private fun runner(vararg args: String) = GradleRunner.create()
    .withProjectDir(projectDir.toFile())
    .withTestKitDir(scratch.resolve("testkit"))
    .withPluginClasspath()
    .withArguments(*args, "--stacktrace")

  private fun run(vararg args: String): BuildResult = runner(*args).build()

  private fun runAndFail(vararg args: String): BuildResult = runner(*args).buildAndFail()
}
