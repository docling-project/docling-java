package ai.docling.gradle.python

import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject

import ai.docling.gradle.generate.GeneratedSourceRoot
import ai.docling.gradle.generate.OutputKind

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.InputChanges
import org.gradle.work.NormalizeLineEndings

/**
 * Runs a Python script at build time with pinned packages and writes its results into [outputDirectory].
 *
 * The script runs through `uv run --no-project --no-config --python <pinned patch version> --with name==version... script`.
 * `uv` comes from a checksum-verified release archive that the `docling-python-generator` plugin resolves and unpacks through Gradle, and it
 * downloads a uv-managed CPython plus the pinned wheels into its own cache. Nothing from the host (Python, uv, an activated virtual or Conda environment, the user site directory, `PYTHON*` or most `UV_*` variables)
 * is used, and `GITHUB_TOKEN` and `GH_TOKEN` are not passed on. With Gradle's `--offline`, uv runs offline too and uses only its cache.
 *
 * Before the script starts, every entry of [packages] is checked with `importlib.metadata.version`, and the build fails if any differs from its pin.
 *
 * Set `sourceSet` (and `outputKind`, default resources) to make the output a root of that source set. The same source set also holds the script
 * (`src/<source set>/scripts`); a task without `sourceSet`, such as one that only feeds a renderer, looks in `main`.
 *
 * The script receives [arguments] followed by `--output <absolute path of [outputFile]>`. The task creates the parent directories of that file.
 * Gradle deletes the files of the previous run before each run, so an output that is renamed or no longer written doesn't linger.
 *
 * ```kotlin
 * tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generateWcWidthCorpus") {
 *   scriptName = "wcwidth/generate_wcwidth_corpus.py"                 // src/test/scripts/wcwidth/...
 *   packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
 *   outputPath = "export/wcwidth_corpus.tsv"
 *   outputDirectory = layout.buildDirectory.dir("generated/resources/wcwidthCorpus")
 *   sourceSet = "test"                                                 // a test resources root
 * }
 * ```
 *
 * `buildSrc/README.md` is the guide: the script contract, every property, renderers and troubleshooting.
 */
@CacheableTask
abstract class RunPythonGenerator : DefaultTask(), GeneratedSourceRoot {
  /** The unpacked `uv` release for the current platform, empty on a platform without one. Not a cache key. */
  @get:Internal
  abstract val uvDirectory: ConfigurableFileCollection

  /** The target triple of the `uv` release for the current platform, absent on a platform without one. Not a cache key. */
  @get:Internal
  abstract val uvTargetTriple: Property<String>

  /** The platform Gradle runs on, for error messages. */
  @get:Internal
  abstract val hostPlatform: Property<String>

  /** The version of `uv`. It only names the cache directory and is not a cache key. */
  @get:Internal
  abstract val uvVersion: Property<String>

  /** The directory for uv's package cache and managed Pythons. Not a cache key. */
  @get:Internal
  abstract val uvHome: DirectoryProperty

  /** Whether Gradle runs with `--offline`, which makes uv use only its cache. Not a cache key. */
  @get:Internal
  abstract val offline: Property<Boolean>

  /**
   * The exact CPython version, such as `3.12.16`. Pinning the patch keeps the output independent of the `uv` version. Optional only so that a
   * missing value fails with the command that repairs it, rather than with Gradle's generic message.
   */
  @get:Input
  @get:Optional
  abstract val pythonVersion: Property<String>

  /** The `major.minor` Python that Docling Serve uses. When set, [pythonVersion] must belong to it. */
  @get:Input
  @get:Optional
  abstract val expectedPythonMinor: Property<String>

  /**
   * The path of the generator script inside the `scripts` directory of [sourceSet] (`main` when that is unset), such as `wcwidth/generate.py`.
   * It is a path, not a pattern. It sets [script] unless [script] is set directly.
   */
  @get:Internal
  abstract val scriptName: Property<String>

  /** The generator script. */
  @get:InputFile
  @get:PathSensitive(PathSensitivity.RELATIVE)
  @get:NormalizeLineEndings
  abstract val script: RegularFileProperty

  /** Additional files or directories the script reads, such as data it is given through [arguments]. */
  @get:InputFiles
  @get:PathSensitive(PathSensitivity.RELATIVE)
  @get:NormalizeLineEndings
  abstract val inputFiles: ConfigurableFileCollection

  /** Pinned packages as `name -> version`. Each is installed at exactly that version and verified before the script runs. */
  @get:Input
  abstract val packages: MapProperty<String, String>

  /** Arguments for the script, passed before the output option. */
  @get:Input
  abstract val arguments: ListProperty<String>

  /** The file the script writes, relative to [outputDirectory], such as `export/data.tsv`. The script gets its absolute path after `--output`. */
  @get:Input
  abstract val outputPath: Property<String>

  /** The directory the script writes to. Gradle deletes the files of the previous run from it before each run. */
  @get:OutputDirectory
  abstract override val outputDirectory: DirectoryProperty

  /** The file the script writes ([outputPath] inside [outputDirectory]), for a task that reads it, such as a renderer. */
  @get:Internal
  val outputFile: Provider<RegularFile>
    get() = outputDirectory.file(outputPath)

  @get:Inject
  protected abstract val execOperations: ExecOperations

  init {
    group = "build"
    outputKind.convention(OutputKind.RESOURCES)
    offline.convention(false)
  }

  /**
   * Taking [InputChanges] makes Gradle delete the outputs of the previous run before each run, since every run of this task is non-incremental.
   * Gradle only deletes files it recorded as this task's outputs, so an output directory shared with another task is never wiped.
   */
  @TaskAction
  fun run(@Suppress("UNUSED_PARAMETER") inputChanges: InputChanges) {
    // The refresh task builds this project too, so the commands below need an override to get past these checks while they repair gradle.properties.
    val pinnedPython = pythonVersion.orNull
      ?: throw GradleException(
        "Gradle property 'pythonVersion' is missing from the generated block of gradle.properties. Regenerate it with Gradle on JDK 21+: " +
          "./gradlew --no-daemon :docling-version-tests:refreshDoclingServeVersions -PpythonVersion=<a patch release of doclingServePythonVersion, such as 3.12.16>, " +
          "then commit gradle.properties. The override only lets the build run; the refresh writes the value of the pinned Docling Serve tag."
      )

    expectedPythonMinor.orNull?.let { minor ->
      val actualMinor = pinnedPython.split('.')
        .take(2)
        .joinToString(".")

      if (actualMinor != minor) {
        throw GradleException(
          "Gradle property 'pythonVersion' ($pinnedPython) is not a $minor release, but 'doclingServePythonVersion' is $minor. " +
            "Regenerate both with Gradle on JDK 21+: ./gradlew --no-daemon :docling-version-tests:refreshDoclingServeVersions -PdoclingServePythonVersion=$actualMinor, " +
            "then commit gradle.properties. The override only lets the build run; the refresh writes the values of the pinned Docling Serve tag."
        )
      }
    }

    val pins = packages.get()
      .toSortedMap()

    for ((name, version) in pins) {
      require(PACKAGE_NAME.matches(name)) { "Invalid Python package name: '$name'" }
      require(PACKAGE_VERSION.matches(version)) { "Invalid version '$version' for Python package '$name'" }
    }

    val outDir = outputDirectory.get().asFile
    val output = outputFile.get().asFile

    require(output.canonicalFile.toPath().startsWith(outDir.canonicalFile.toPath())) { "outputPath '${outputPath.get()}' must stay inside the output directory" }

    val uv = findUv()

    output.parentFile.mkdirs()

    // Pins go through a file so no JSON has to survive command-line quoting on Windows.
    val pinsFile = temporaryDir.resolve("pins.json")
    pinsFile.writeText(pins.entries.joinToString(",", "{", "}") { "\"${it.key}\":\"${it.value}\"" })

    val bootstrap = temporaryDir.resolve("bootstrap.py")
    bootstrap.writeText(
      RunPythonGenerator::class.java.getResourceAsStream("bootstrap.py")?.use { it.readBytes().toString(Charsets.UTF_8) }
        ?: throw IllegalStateException("Missing resource bootstrap.py")
    )

    val home = uvHome.get().asFile
    val scriptFile = script.get().asFile
    val stdout = ByteArrayOutputStream()
    val stderr = ByteArrayOutputStream()

    val result = execOperations.exec {
      executable = uv.absolutePath
      workingDir = temporaryDir
      args("run", "--no-project", "--no-config", "--python", pinnedPython)

      for ((name, version) in pins) {
        args("--with", "$name==$version")
      }

      args(bootstrap.absolutePath, pinsFile.absolutePath, scriptFile.absolutePath)
      args(arguments.get())
      args("--output", output.absolutePath)

      // Start from the inherited environment, but drop everything that could change which Python or packages are used.
      environment.keys.removeIf(::isScrubbed)

      environment("UV_CACHE_DIR", home.resolve("cache").absolutePath)
      environment("UV_PYTHON_INSTALL_DIR", home.resolve("python").absolutePath)
      environment("UV_PYTHON_PREFERENCE", "only-managed")
      environment("PYTHONHASHSEED", "0")
      environment("PYTHONUTF8", "1")

      // Without --with pins uv runs the managed interpreter itself rather than an ephemeral venv, so keep the user site directory (and its usercustomize.py) off sys.path.
      environment("PYTHONNOUSERSITE", "1")

      if (offline.get()) {
        environment("UV_OFFLINE", "1")
      }

      standardOutput = stdout
      errorOutput = stderr
      isIgnoreExitValue = true
    }

    if (stdout.size() > 0) {
      logger.info(stdout.toString(Charsets.UTF_8))
    }

    if (result.exitValue != 0) {
      throw GradleException("Python generator '${scriptFile.name}' failed with exit code ${result.exitValue}:\n${stderr.toString(Charsets.UTF_8).trim()}")
    }
    else if (stderr.size() > 0) {
      logger.info(stderr.toString(Charsets.UTF_8))
    }
  }

  private fun findUv(): File {
    if (!uvTargetTriple.isPresent) {
      throw GradleException(UvRelease.unsupportedPlatformMessage(hostPlatform.get()))
    }

    return uvDirectory.asFileTree
      .matching { include("**/uv", "**/uv.exe") }
      .files
      .firstOrNull()
      ?: throw GradleException("No uv executable found for uv ${uvVersion.get()} (${uvTargetTriple.get()})")
  }

  private companion object {
    val PACKAGE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
    val PACKAGE_VERSION = Regex("[A-Za-z0-9][A-Za-z0-9.+!_-]*")

    /**
     * `UV_*` settings that only say how to reach package and interpreter servers (mirrors, proxies' TLS, timeouts, offline mode).
     * They don't change which packages or interpreter are installed, so they stay available for corporate networks. All other `UV_*` variables are dropped.
     */
    val PASSED_THROUGH_UV_VARIABLES = setOf(
      "UV_DEFAULT_INDEX",
      "UV_INDEX_URL",
      "UV_EXTRA_INDEX_URL",
      "UV_INSECURE_HOST",
      "UV_NATIVE_TLS",
      "UV_SYSTEM_CERTS",
      "UV_HTTP_TIMEOUT",
      "UV_CONCURRENT_DOWNLOADS",
      "UV_OFFLINE",
      "UV_PYTHON_INSTALL_MIRROR",
    )

    /** An activated virtual or Conda environment, which uv would consider as the interpreter even with only managed Pythons allowed. */
    val ACTIVE_ENVIRONMENT_VARIABLES = setOf("VIRTUAL_ENV", "CONDA_PREFIX")

    /** GitHub tokens a CI step may have set; a generator never needs them. */
    val TOKEN_VARIABLES = setOf("GITHUB_TOKEN", "GH_TOKEN")

    fun isScrubbed(name: String): Boolean {
      val key = name.uppercase()

      return key.startsWith("PYTHON") || (key in ACTIVE_ENVIRONMENT_VARIABLES) || (key in TOKEN_VARIABLES) || (key.startsWith("UV_") && (key !in PASSED_THROUGH_UV_VARIABLES))
    }
  }
}
