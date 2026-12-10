package ai.docling.gradle.generate

import java.util.concurrent.Callable

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension

/**
 * Adds the output of every [GeneratedSourceRoot] task to the source set it names, as Java sources or resources.
 *
 * The directories are file collections that resolve lazily, so tasks registered at any point are picked up, and the task dependencies come from the
 * output directory properties.
 */
class GeneratedSourcesPlugin : Plugin<Project> {
  override fun apply(project: Project) {
    project.pluginManager.withPlugin("java-base") {
      project.extensions.getByType(JavaPluginExtension::class.java).sourceSets.all {
        java.srcDir(outputs(project, name, OutputKind.JAVA))
        resources.srcDir(outputs(project, name, OutputKind.RESOURCES))
      }
    }
  }

  private fun outputs(project: Project, sourceSetName: String, kind: OutputKind) = project.files(
    Callable {
      project.tasks.withType(GeneratedSourceRoot::class.java)
        .filter { (it.outputSourceSet.orNull == sourceSetName) && (it.outputKind.orNull == kind) }
        .map { it.outputDirectory }
    }
  )
}
