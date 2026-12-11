package ai.docling.gradle.python

import javax.inject.Inject

import org.gradle.api.GradleException
import org.gradle.api.artifacts.transform.InputArtifact
import org.gradle.api.artifacts.transform.TransformAction
import org.gradle.api.artifacts.transform.TransformOutputs
import org.gradle.api.artifacts.transform.TransformParameters
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.FileSystemLocation
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity

/**
 * Verifies the SHA-256 of a `uv` release archive and unpacks it. Gradle runs it once per archive and machine and keeps the result in its transforms
 * cache, so the generator tasks reuse one unpacked `uv`.
 *
 * It isn't a `@CacheableTransform`: unpacking is fast, and a native executable doesn't belong in a shared build cache.
 */
abstract class ExtractUv : TransformAction<ExtractUv.Parameters> {
  interface Parameters : TransformParameters {
    /** The `uv` version, for error messages. */
    @get:Input
    val uvVersion: Property<String>

    /** The target triple of the archive, for error messages. Absent on a platform the build doesn't support, where no archive is resolved. */
    @get:Input
    @get:Optional
    val targetTriple: Property<String>

    /** The SHA-256 the archive must have. Absent when `uv-checksums.properties` has no row for the archive, which fails the transform. */
    @get:Input
    @get:Optional
    val sha256: Property<String>
  }

  @get:InputArtifact
  @get:PathSensitive(PathSensitivity.NAME_ONLY)
  abstract val archive: Provider<FileSystemLocation>

  @get:Inject
  abstract val archiveOperations: ArchiveOperations

  @get:Inject
  abstract val fileSystemOperations: FileSystemOperations

  override fun transform(outputs: TransformOutputs) {
    val file = archive.get().asFile
    val expected = parameters.sha256.orNull
      ?: throw GradleException(UvRelease.missingChecksumMessage(parameters.uvVersion.get(), parameters.targetTriple.getOrElse(file.name)))

    UvRelease.verifySha256(file, expected)

    val directory = outputs.dir("uv")

    fileSystemOperations.copy {
      from(if (file.name.endsWith(".zip")) archiveOperations.zipTree(file) else archiveOperations.tarTree(file))
      into(directory)
    }

    val executables = directory.walk()
      .filter { it.isFile && (it.name in UV_EXECUTABLES) }
      .toList()

    if (executables.isEmpty()) {
      throw GradleException("No uv executable found in ${file.name}")
    }

    for (executable in executables) {
      executable.setExecutable(true)
    }
  }

  internal companion object {
    val UV_EXECUTABLES = setOf("uv", "uv.exe")
  }
}
