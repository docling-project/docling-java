package ai.docling.gradle.python

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import javax.inject.Inject

import ai.docling.gradle.generate.GeneratedSourceRoot
import ai.docling.gradle.generate.OutputKind

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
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

/**
 * Runs a Python script at build time with pinned packages and writes its results into [outputDirectory].
 *
 * The script runs through `uv run --no-project --no-config --python <pinned patch version> --with name==version... script`.
 * `uv` comes from a checksum-verified release archive that the `docling-python-generator` plugin resolves through Gradle, and it downloads a
 * uv-managed CPython plus the pinned wheels into its own cache. Nothing from the host (Python, uv, `PYTHON*` or most `UV_*` variables) is used.
 *
 * Before the script starts, every entry of [packages] is checked with `importlib.metadata.version`, and the build fails if any differs from its pin.
 *
 * Set `sourceSet` (and `outputKind`, default resources) to make the output a root of that source set. The same source set also holds the script
 * (`src/<source set>/scripts`); a task without `sourceSet`, such as one that only feeds a renderer, looks in `main`.
 *
 * The script receives [arguments] followed by `--output <absolute path of [outputPath] inside [outputDirectory]>`. The task creates the
 * parent directories of that file.
 */
@CacheableTask
abstract class RunPythonGenerator : DefaultTask(), GeneratedSourceRoot {
  /** The `uv` release archive for the current platform. Not a cache key. */
  @get:Internal
  abstract val uvArchive: ConfigurableFileCollection

  /** The version of `uv`. It only names the cache directory and is not a cache key. */
  @get:Internal
  abstract val uvVersion: Property<String>

  /** The SHA-256 the `uv` archive must have. Not a cache key. */
  @get:Internal
  abstract val uvSha256: Property<String>

  /** The directory for uv's package cache and managed Pythons. Not a cache key. */
  @get:Internal
  abstract val uvHome: DirectoryProperty

  /** The exact CPython version, such as `3.12.16`. Pinning the patch keeps the output independent of the `uv` version. */
  @get:Input
  abstract val pythonVersion: Property<String>

  /** The `major.minor` Python that Docling Serve uses. When set, [pythonVersion] must belong to it. */
  @get:Input
  @get:Optional
  abstract val expectedPythonMinor: Property<String>

  /** The path of the generator script inside the `scripts` directory of [sourceSet] (`main` when that is unset). It sets [script] unless [script] is set directly. */
  @get:Internal
  abstract val scriptName: Property<String>

  /** The generator script. */
  @get:InputFile
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val script: RegularFileProperty

  /** Additional files or directories the script reads, such as data it is given through [arguments]. */
  @get:InputFiles
  @get:PathSensitive(PathSensitivity.RELATIVE)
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

  /** The directory the script writes to. It is emptied before each run. */
  @get:OutputDirectory
  abstract override val outputDirectory: DirectoryProperty

  @get:Inject
  protected abstract val execOperations: ExecOperations

  @get:Inject
  protected abstract val archiveOperations: ArchiveOperations

  @get:Inject
  protected abstract val fileSystemOperations: FileSystemOperations

  init {
    group = "build"
    outputKind.convention(OutputKind.RESOURCES)
  }

  @TaskAction
  fun run() {
    val pinnedPython = pythonVersion.get()

    expectedPythonMinor.orNull?.let { minor ->
      val actualMinor = pinnedPython.split('.')
        .take(2)
        .joinToString(".")

      if (actualMinor != minor) {
        throw GradleException("Gradle property 'pythonVersion' ($pinnedPython) is not a $minor release, but Docling Serve uses Python $minor. Run :docling-version-tests:refreshDoclingServeVersions on JDK 21+ to update the generated 'pythonVersion', then commit gradle.properties.")
      }
    }

    val pins = packages.get()
    pins.forEach { (name, version) ->
      require(PACKAGE_NAME.matches(name)) { "Invalid Python package name: '$name'" }
      require(PACKAGE_VERSION.matches(version)) { "Invalid version '$version' for Python package '$name'" }
    }

    val uv = extractUv()
    val outDir = outputDirectory.get().asFile

    outDir.deleteRecursively()
    outDir.mkdirs()

    val outputFile = outDir.resolve(outputPath.get())

    require(outputFile.canonicalFile.toPath().startsWith(outDir.canonicalFile.toPath())) { "outputPath '${outputPath.get()}' must stay inside the output directory" }
    outputFile.parentFile.mkdirs()

    // Pins go through a file so no JSON has to survive command-line quoting on Windows.
    val pinsFile = temporaryDir.resolve("pins.json")
    pinsFile.writeText(pins.entries.sortedBy { it.key }.joinToString(",", "{", "}") { "\"${it.key}\":\"${it.value}\"" })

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
      pins.entries.sortedBy { it.key }.forEach { (name, version) -> args("--with", "$name==$version") }
      args(bootstrap.absolutePath, pinsFile.absolutePath, scriptFile.absolutePath)
      args(arguments.get())
      args("--output", outputFile.absolutePath)

      // Start from the inherited environment, but drop everything that could change which Python or packages are used.
      environment.keys.removeIf {
        key -> key.uppercase().let {
          it.startsWith("PYTHON") || (it == "VIRTUAL_ENV") || (it.startsWith("UV_") && (it !in PASSED_THROUGH_UV_VARIABLES))
        }
      }

      environment("UV_CACHE_DIR", home.resolve("cache").absolutePath)
      environment("UV_PYTHON_INSTALL_DIR", home.resolve("python").absolutePath)
      environment("UV_PYTHON_PREFERENCE", "only-managed")
      environment("PYTHONHASHSEED", "0")
      environment("PYTHONUTF8", "1")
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
  }

  private fun extractUv(): java.io.File {
    val archive = uvArchive.singleFile
    val expected = uvSha256.get()
    val actual = MessageDigest.getInstance("SHA-256").let { digest ->
      archive.inputStream().use { input ->
        val buffer = ByteArray(8192)

        generateSequence {
          input.read(buffer).takeIf { it >= 0 }
        }
          .forEach { digest.update(buffer, 0, it) }
      }

      digest.digest().joinToString("") { "%02x".format(it) }
    }

    if (!actual.equals(expected, ignoreCase = true)) {
      throw GradleException("SHA-256 mismatch for ${archive.name}: expected $expected, found $actual")
    }

    val uvDir = temporaryDir.resolve("uv")

    fileSystemOperations.sync {
      from(if (archive.name.endsWith(".zip")) archiveOperations.zipTree(archive) else archiveOperations.tarTree(archive))
      into(uvDir)
    }

    val uv = uvDir.walk().firstOrNull { it.isFile && ((it.name == "uv") || (it.name == "uv.exe")) }
      ?: throw GradleException("No uv executable found in ${archive.name}")

    uv.setExecutable(true)
    return uv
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
  }
}
