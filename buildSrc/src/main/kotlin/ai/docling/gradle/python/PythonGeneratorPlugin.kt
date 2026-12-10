package ai.docling.gradle.python

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension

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
 */
class PythonGeneratorPlugin : Plugin<Project> {
  override fun apply(project: Project) {
    val uvVersion = project.providers.gradleProperty("uvVersion").orNull
      ?: project.extensions.findByType(VersionCatalogsExtension::class.java)
        ?.find("libs")
        ?.flatMap { it.findVersion("uv") }
        ?.map { it.requiredVersion }
        ?.orElse(null)
      ?: throw GradleException("The docling-python-generator plugin needs a 'uv' version in the 'libs' version catalog")

    val asset = UvRelease.assetFor(System.getProperty("os.name"), System.getProperty("os.arch"))
    val sha256 = UvRelease.sha256(uvVersion, asset.targetTriple)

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

    val uvToolDependencies = project.configurations.dependencyScope(UV_TOOL_CONFIGURATION)
    val uvTool = project.configurations.resolvable("${UV_TOOL_CONFIGURATION}Classpath") {
      extendsFrom(uvToolDependencies.get())
      isTransitive = false
    }

    project.dependencies.add(UV_TOOL_CONFIGURATION, "$UV_GROUP:uv:$uvVersion:${asset.targetTriple}@${asset.extension}")

    val layout = project.layout
    val defaultCacheRoot = layout.projectDirectory.dir(project.gradle.gradleUserHomeDir.resolve("caches/docling-uv").absolutePath)
    val cacheRoot = project.providers.gradleProperty("docling.python.cacheDir")
      .map { layout.projectDirectory.dir(it) }
      .orElse(defaultCacheRoot)

    project.tasks.register("cleanPythonCache", CleanPythonCache::class.java) {
      group = "build"
      description = "Deletes the uv cache (downloaded Pythons and wheels) used by the Python generators."
      this.cacheRoot.set(cacheRoot)
    }

    project.tasks.withType(RunPythonGenerator::class.java).configureEach {
      uvArchive.from(uvTool)
      this.uvVersion.set(uvVersion)
      uvSha256.set(sha256)
      uvHome.set(cacheRoot.map { it.dir(uvVersion) })
      pythonVersion.convention(project.providers.gradleProperty("pythonVersion"))
      expectedPythonMinor.convention(project.providers.gradleProperty("doclingServePythonVersion"))
    }
  }

  private companion object {
    const val UV_GROUP = "astral-sh"
    const val UV_TOOL_CONFIGURATION = "uvTool"
  }
}
