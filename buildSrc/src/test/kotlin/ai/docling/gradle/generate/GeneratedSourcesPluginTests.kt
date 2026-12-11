package ai.docling.gradle.generate

import java.io.File
import java.nio.file.Path

import org.assertj.core.api.Assertions.assertThat
import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.SourceSet
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class GeneratedSourcesPluginTests {
  @Test
  fun addsAJavaRootAndMakesCompileJavaDependOnTheGenerator(@TempDir tempDir: Path) {
    val project = javaProject(tempDir)
    val generator = register(project, "generateJava", "main", OutputKind.JAVA)

    assertThat(sourceSet(project, "main").java.srcDirs).contains(outputOf(generator))
    assertThat(sourceSet(project, "main").resources.srcDirs).doesNotContain(outputOf(generator))
    assertThat(dependenciesOf(project, "compileJava")).contains(generator)
  }

  @Test
  fun addsAResourcesRootOfTheNamedSourceSet(@TempDir tempDir: Path) {
    val project = javaProject(tempDir)
    val generator = register(project, "generateResources", "test", OutputKind.RESOURCES)

    assertThat(sourceSet(project, "test").resources.srcDirs).contains(outputOf(generator))
    assertThat(sourceSet(project, "main").resources.srcDirs).doesNotContain(outputOf(generator))
    assertThat(dependenciesOf(project, "processTestResources")).contains(generator)
    assertThat(dependenciesOf(project, "processResources")).doesNotContain(generator)
  }

  @Test
  fun leavesATaskWithoutSourceSetUnwired(@TempDir tempDir: Path) {
    val project = javaProject(tempDir)
    val generator = register(project, "generateData", null, OutputKind.JAVA)

    assertThat(project.extensions.getByType(JavaPluginExtension::class.java).sourceSets.flatMap { it.java.srcDirs + it.resources.srcDirs })
      .doesNotContain(outputOf(generator))
    assertThat(dependenciesOf(project, "compileJava")).doesNotContain(generator)
  }

  @Test
  fun addsEveryTaskOfTheSameSourceSet(@TempDir tempDir: Path) {
    val project = javaProject(tempDir)
    val first = register(project, "generateFirst", "main", OutputKind.JAVA)
    val second = register(project, "generateSecond", "main", OutputKind.JAVA)

    assertThat(sourceSet(project, "main").java.srcDirs).contains(outputOf(first), outputOf(second))
    assertThat(dependenciesOf(project, "compileJava")).contains(first, second)
  }

  private fun javaProject(tempDir: Path): Project {
    val project = ProjectBuilder.builder()
      .withProjectDir(tempDir.toFile())
      .build()

    project.pluginManager.apply(GeneratedSourcesPlugin::class.java)
    project.pluginManager.apply("java")
    return project
  }

  private fun register(project: Project, name: String, sourceSetName: String?, kind: OutputKind): FakeGenerator =
    project.tasks.register(name, FakeGenerator::class.java) {
      sourceSetName?.let { sourceSet.set(it) }
      outputKind.set(kind)
      outputDirectory.set(project.layout.buildDirectory.dir("generated/$name"))
    }.get()

  private fun sourceSet(project: Project, name: String): SourceSet = project.extensions.getByType(JavaPluginExtension::class.java).sourceSets.getByName(name)

  private fun outputOf(task: FakeGenerator): File = task.outputDirectory.get().asFile

  private fun dependenciesOf(project: Project, taskName: String): Set<Task> {
    val task = project.tasks.getByName(taskName)

    return task.taskDependencies.getDependencies(task)
  }

  abstract class FakeGenerator : DefaultTask(), GeneratedSourceRoot {
    @get:OutputDirectory
    abstract override val outputDirectory: DirectoryProperty
  }
}
