package ai.docling.gradle.python

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask

/**
 * Deletes everything `uv` cached for the Python generators: downloaded interpreters and wheels, for every `uv` version.
 * The next generator run downloads them again.
 */
@UntrackedTask(because = "Deletes a cache directory outside the project")
abstract class CleanPythonCache : DefaultTask() {
  /** The directory that holds one subdirectory per `uv` version. */
  @get:Internal
  abstract val cacheRoot: DirectoryProperty

  @TaskAction
  fun clean() {
    val root = cacheRoot.get().asFile

    if (root.exists()) {
      logger.lifecycle("Deleting ${root.absolutePath}")
      root.deleteRecursively()
    }
  }
}
