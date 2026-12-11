package ai.docling.gradle.export

import java.io.File

import org.gradle.api.Project
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RelativePath
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.Sync
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.repositories

data class DoclingCoreExportFixtures(val manifest: Provider<RegularFile>, val sources: Provider<File>)

fun Project.registerDoclingCoreExportFixtures(version: Provider<String>): DoclingCoreExportFixtures {
  repositories {
    exclusiveContent {
      forRepository {
        ivy {
          name = "doclingCoreSources"
          setUrl("https://github.com/docling-project/docling-core/archive/refs/tags/")
          patternLayout { artifact("v[revision].[ext]") }
          metadataSources { artifact() }
        }
      }
      filter { includeGroup("docling-project.docling-core") }
    }
  }

  val goldenManifest = layout.file(extensions.getByType<SourceSetContainer>().named("test").map { test ->
    test.resources.matching {
      include("export/golden/golden_sources.tsv")
    }.singleFile
  })

  val goldenDocuments = providers.fileContents(goldenManifest).asText.map { manifest ->
    manifest.lines()
      .filter { it.isNotBlank() && !it.startsWith("#") }
      .map { it.split('\t')[1] }
  }

  // A detached configuration keeps the source archive out of the published dependency metadata (and the SBOM).
  val extractDoclingCoreTestData = tasks.register<Sync>("extractDoclingCoreTestData") {
    description = "Extracts the documents of golden_sources.tsv from the source archive of docling-core at the tag of doclingCoreVersion."

    val archive = configurations.detachedConfiguration(
      dependencies.create("docling-project.docling-core:docling-core-sources:${version.get()}@tar.gz")
    )

    from(tarTree(archive.elements.map { it.single() })) {
      include(goldenDocuments.get().map { "*/tests/data/doc/$it" })
      eachFile { relativePath = RelativePath(true, *relativePath.segments.drop(4).toTypedArray()) }
      includeEmptyDirs = false
    }

    into(layout.buildDirectory.dir("docling-core-test-data/doc"))
  }

  return DoclingCoreExportFixtures(goldenManifest, extractDoclingCoreTestData.map { it.destinationDir })
}
