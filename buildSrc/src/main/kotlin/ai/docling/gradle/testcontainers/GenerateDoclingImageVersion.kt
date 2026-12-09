package ai.docling.gradle.testcontainers

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

/**
 * Generates the package-private {@code DoclingServeImageVersion} constant class from the configured
 * {@code doclingServeTag} Gradle property so {@code DoclingServeContainerConfig} keeps its
 * compile-time constant fields derived from a single pin.
 */
@CacheableTask
abstract class GenerateDoclingImageVersion : DefaultTask() {
  /** Docling Serve image tag supplied from the {@code doclingServeTag} Gradle property. */
  @get:Input
  abstract val doclingServeTag: Property<String>

  /** Root directory for the generated Java source tree. */
  @get:OutputDirectory
  abstract val outputDirectory: DirectoryProperty

  @TaskAction
  fun generate() {
    val tag = doclingServeTag.get().trim()
    require(tag.isNotEmpty()) { "Gradle property 'doclingServeTag' must not be blank" }
    require(tag.none { (it == '"') || (it == '\\') || (it == '\r') || (it == '\n') }) {
      "Gradle property 'doclingServeTag' contains invalid characters: $tag"
    }

    val packageDir = outputDirectory.dir("ai/docling/testcontainers/serve/config").get().asFile
    packageDir.mkdirs()

    val sourceFile = packageDir.resolve("DoclingServeImageVersion.java")
    sourceFile.writeText(
      """
      package ai.docling.testcontainers.serve.config;

      final class DoclingServeImageVersion {
        // The docling-serve value
        static final String VALUE = "$tag";

        private DoclingServeImageVersion() {
        }
      }
      """.trimIndent() + "\n"
    )
  }
}
