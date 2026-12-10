package ai.docling.gradle.generate

import org.gradle.api.Task
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal

/**
 * A task whose [outputDirectory] becomes a source or resource root of a source set. The `docling-generated-sources` plugin adds the directory to
 * the source set named by [outputSourceSet], so the build script doesn't, and Gradle derives the task dependency from the directory property.
 */
interface GeneratedSourceRoot : Task {
  /** The source set that consumes [outputDirectory]. When absent, the output isn't wired anywhere. */
  @get:Internal
  val outputSourceSet: Property<String>

  /** How [outputSourceSet] uses [outputDirectory]. */
  @get:Internal
  val outputKind: Property<OutputKind>

  /** The directory the task writes to. Implementations override it and annotate the override as the task's output. */
  @get:Internal
  val outputDirectory: DirectoryProperty
}

/** What a source set does with the output directory of a [GeneratedSourceRoot]. */
enum class OutputKind {
  /** The directory is an additional Java source root. */
  JAVA,

  /** The directory is an additional resources root. */
  RESOURCES,
}
