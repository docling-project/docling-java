package ai.docling.gradle.export

import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RelativePath
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.Sync

import javax.inject.Inject

/**
 * Extracts `tests/data/doc` from the source archive of Python docling-core at the tag of `doclingCoreVersion`,
 * so the Markdown/text export golden files are generated from the test documents of that version.
 *
 * Gradle resolves and caches the archive, so the extraction also works with `--offline` once it is cached.
 */
abstract class ExtractDoclingCoreTestData : Sync() {
  /** The docling-core source archive (`docling-core-<version>.tar.gz`). */
  @get:InputFiles
  @get:PathSensitive(PathSensitivity.NONE)
  abstract val sourceArchive: ConfigurableFileCollection

  @get:Inject
  protected abstract val archives: ArchiveOperations

  init {
    from(sourceArchive.elements.map { files -> archives.tarTree(files.single().asFile) }) {
      include("*/tests/data/doc/**")
      eachFile { relativePath = RelativePath(true, *relativePath.segments.drop(4).toTypedArray()) }
      includeEmptyDirs = false
    }
  }
}
