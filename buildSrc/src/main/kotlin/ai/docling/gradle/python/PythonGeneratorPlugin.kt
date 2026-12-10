package ai.docling.gradle.python

import java.io.File

import ai.docling.gradle.generate.GeneratedSourcesPlugin

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.artifacts.type.ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE
import org.gradle.api.file.SourceDirectorySet
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.SourceSetContainer

/**
 * Wires the shared runtime for build-time Python generators: the checksum-verified `uv` archive, its repository, the pinned Python version
 * and the cache directory. Every [RunPythonGenerator] task in the project gets these as defaults, so a generator only declares its script,
 * pinned packages and outputs.
 *
 * Inputs:
 *
 * - `uv` in the `libs` version catalog (`gradle/libs.versions.toml`), or the Gradle property `uvVersion` to override it; the SHA-256 sums live in `uv-checksums.properties`.
 * - Gradle property `pythonVersion`, the exact CPython patch release (`3.12.16`).
 * - Optional Gradle property `doclingServePythonVersion`, the `major.minor` Python of Docling Serve; builds fail if `pythonVersion` is a different minor.
 *
 * In the root `gradle.properties` both properties are generated, never edited by hand. The weekly Docling Serve version tester
 * (`:docling-version-tests:refreshDoclingServeVersions`) writes the minor from the `.python-version` of the pinned Docling Serve tag, and the newest
 * patch release of it that this `uv` can download on every supported platform.
 * - Optional Gradle property `docling.python.cacheDir`, to move the cache from the Gradle user home (`caches/docling-uv`), for example into the project.
 *
 * The `uv` archive for the host platform is only looked up, downloaded and unpacked (by the [ExtractUv] artifact transform) when a generator task
 * runs. A platform without a `uv` build, or a missing checksum, therefore fails only the generator tasks, never the configuration of the build.
 *
 * It is a binary plugin rather than a precompiled script plugin so that it and [RunPythonGenerator] can be unit tested with TestKit.
 */
class PythonGeneratorPlugin : Plugin<Project> {
  override fun apply(project: Project) {
    project.pluginManager.apply(GeneratedSourcesPlugin::class.java)

    val uvVersion = project.providers.gradleProperty("uvVersion").orNull
      ?: project.extensions.findByType(VersionCatalogsExtension::class.java)
        ?.find("libs")
        ?.flatMap { it.findVersion("uv") }
        ?.map { it.requiredVersion }
        ?.orElse(null)
      ?: throw GradleException("The docling-python-generator plugin needs a 'uv' version in the 'libs' version catalog")

    val isMusl = project.providers.of(MuslLibc::class.java) {}
    val platform = isMusl.map { UvRelease.HostPlatform(System.getProperty("os.name"), System.getProperty("os.arch"), it) }
    val asset = project.providers.provider { UvRelease.assetFor(platform.get()) }

    project.repositories.exclusiveContent {
      forRepository {
        project.repositories.ivy {
          name = "uvReleases"
          setUrl("https://github.com/astral-sh/uv/releases/download/")
          patternLayout { artifact("[revision]/[module]-[classifier].[ext]") }
          metadataSources { artifact() }
        }
      }
      filter { includeGroup(UV_GROUP) }
    }

    val dependencies = project.dependencies

    // The dependency is added when the configuration is resolved, which only a running generator task does. On a platform without uv it stays
    // empty, and the task reports the platform.
    val uvToolDependencies = project.configurations.dependencyScope(UV_TOOL_CONFIGURATION) {
      withDependencies {
        asset.orNull?.let { add(dependencies.create("$UV_GROUP:uv:$uvVersion:${it.targetTriple}@${it.extension}")) }
      }
    }
    val uvTool = project.configurations.resolvable("${UV_TOOL_CONFIGURATION}Classpath") {
      extendsFrom(uvToolDependencies.get())
      isTransitive = false
    }

    for (extension in listOf("tar.gz", "zip")) {
      dependencies.registerTransform(ExtractUv::class.java) {
        from.attribute(ARTIFACT_TYPE_ATTRIBUTE, extension)
        to.attribute(ARTIFACT_TYPE_ATTRIBUTE, UV_DIRECTORY_TYPE)
        parameters {
          this.uvVersion.set(uvVersion)
          targetTriple.set(asset.map { it.targetTriple })
          sha256.set(asset.map { UvRelease.sha256(uvVersion, it.targetTriple) ?: "" }.filter { it.isNotEmpty() })
        }
      }
    }

    val uvDirectory = uvTool.map { configuration ->
      configuration.incoming
        .artifactView { attributes { attribute(ARTIFACT_TYPE_ATTRIBUTE, UV_DIRECTORY_TYPE) } }
        .files
    }

    val layout = project.layout
    val defaultCacheRoot = project.objects.directoryProperty().fileValue(project.gradle.gradleUserHomeDir.resolve("caches/docling-uv"))
    val cacheRoot = project.providers.gradleProperty("docling.python.cacheDir")
      .map { layout.projectDirectory.dir(it) }
      .orElse(defaultCacheRoot)
    val isOffline = project.gradle.startParameter.isOffline

    project.tasks.register("cleanPythonCache", CleanPythonCache::class.java) {
      group = "build"
      description = "Deletes the uv cache (downloaded Pythons and wheels) used by the Python generators."
      this.cacheRoot.set(cacheRoot)
    }

    project.tasks.withType(RunPythonGenerator::class.java).configureEach {
      this.uvDirectory.from(uvDirectory)
      this.uvVersion.set(uvVersion)
      hostPlatform.set(platform.map { it.toString() })
      uvTargetTriple.set(asset.map { it.targetTriple })
      uvHome.set(cacheRoot.map { it.dir(uvVersion) })
      offline.set(isOffline)
      pythonVersion.convention(project.providers.gradleProperty("pythonVersion"))
      expectedPythonMinor.convention(project.providers.gradleProperty("doclingServePythonVersion"))
    }

    // Every source set gets a `pythonScripts` directory set (`src/<source set>/scripts`), the way the Groovy and Kotlin plugins add theirs, and
    // `scriptName` resolves in it.
    project.pluginManager.withPlugin("java-base") {
      val sourceSets = project.extensions.getByType(JavaPluginExtension::class.java).sourceSets

      sourceSets.all {
        val scripts = project.objects.sourceDirectorySet(PYTHON_SCRIPTS_EXTENSION, "$name generator scripts")

        scripts.srcDir("src/$name/scripts")
        extensions.add(SourceDirectorySet::class.java, PYTHON_SCRIPTS_EXTENSION, scripts)
      }

      project.tasks.withType(RunPythonGenerator::class.java).configureEach {
        val scriptFile = sourceSet.orElse("main").zip(scriptName) { sourceSetName, name -> findScript(sourceSets, sourceSetName, name) }

        script.convention(layout.file(scriptFile))
      }
    }
  }

  internal companion object {
    const val PYTHON_SCRIPTS_EXTENSION = "pythonScripts"
    const val UV_GROUP = "astral-sh"
    const val UV_TOOL_CONFIGURATION = "uvTool"
    const val UV_DIRECTORY_TYPE = "uv-directory"

    /** Resolves [name] as a path, not a pattern, in the script directories of the source set. */
    fun findScript(sourceSets: SourceSetContainer, sourceSetName: String, name: String): File {
      val directories = sourceSets.getByName(sourceSetName).pythonScripts.srcDirs
      val matches = directories.map { it.resolve(name) }.filter { it.isFile }

      return when (matches.size) {
        1 -> matches.single()
        0 -> throw GradleException("Generator script '$name' not found in the scripts of source set '$sourceSetName'. Searched: ${describe(directories)}")
        else -> throw GradleException("Generator script '$name' found more than once in the scripts of source set '$sourceSetName': ${describe(matches)}")
      }
    }

    private fun describe(files: Collection<File>) = files.joinToString(", ") { it.path }
  }
}

/** The generator scripts of this source set (`src/<source set>/scripts`), added by the `docling-python-generator` plugin. */
val SourceSet.pythonScripts: SourceDirectorySet
  get() = extensions.getByName(PythonGeneratorPlugin.PYTHON_SCRIPTS_EXTENSION) as SourceDirectorySet
