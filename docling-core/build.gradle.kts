plugins {
  id("docling-java-shared")
  id("docling-release")
  id("docling-lombok")
  id("docling-native-image")
  id("docling-python-generator")
}

description = "Docling Core"

nativeImageMetadata {
  // Generated, package-private constants holder: WcWidth reads its arrays directly and nothing reflects on it.
  excludeClasses("ai.docling.core.WcWidthTables")
}

val generateWcWidthTablesData = tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generateWcWidthTablesData") {
  description = "Runs generate_wcwidth_tables.py with the pinned wcwidth to dump the Unicode width tables as JSON."
  scriptName = "wcwidth/generate_wcwidth_tables.py"
  packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
  outputPath = "wcwidth_tables.json"
  outputDirectory = layout.buildDirectory.dir("generated/data/wcwidthTables")
}

tasks.register<ai.docling.gradle.wcwidth.GenerateWcWidthTables>("generateWcWidthTables") {
  group = "build"
  description = "Renders the package-private WcWidthTables class from the generated wcwidth JSON."
  tablesJson = generateWcWidthTablesData.flatMap { it.outputFile }
  outputDirectory = layout.buildDirectory.dir("generated/sources/wcwidthTables/java/main")
}

tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generateWcWidthCorpus") {
  description = "Runs generate_wcwidth_corpus.py with the pinned wcwidth to write the differential test corpus."
  scriptName = "wcwidth/generate_wcwidth_corpus.py"
  packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
  outputPath = "export/wcwidth_corpus.tsv"
  outputDirectory = layout.buildDirectory.dir("generated/resources/wcwidthCorpus")
  sourceSet = "test"
}

// The Markdown/text export golden files (#851): docling-core's tests/data/doc at the tag of doclingCoreVersion,
// downloaded by Gradle from the GitHub source archive so it is cached and --offline works.
val pinnedDoclingCoreVersion = providers.gradleProperty("doclingCoreVersion")

tasks.named<Javadoc>("javadoc") {
  // The Javadoc of toMarkdown() and toText() names the docling-core version that the export matches.
  inputs.property("doclingCoreVersion", pinnedDoclingCoreVersion)
  (options as StandardJavadocDocletOptions).tags(
    "pythonExport:m:Python docling-core ${pinnedDoclingCoreVersion.get()}"
  )
}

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

// The golden file name and upstream file name of each document that generate_golden_files.py exports. Gradle extracts exactly these
// documents, and the script reads the same file, so the two cannot drift apart.
val goldenManifest = layout.file(sourceSets.test.map { test ->
  test.resources.matching {
    include("export/golden/golden_sources.tsv")
  }.singleFile
})
val goldenDocuments = providers.fileContents(goldenManifest).asText.map { manifest ->
  manifest.lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t')[1] }
}

// A detached configuration keeps the source archive out of the published dependency metadata (and the SBOM).
val extractDoclingCoreTestData = tasks.register<Sync>("extractDoclingCoreTestData") {
  description = "Extracts the documents of golden_sources.tsv from the source archive of docling-core at the tag of doclingCoreVersion."
  val archive = configurations.detachedConfiguration(
    dependencies.create("docling-project.docling-core:docling-core-sources:${pinnedDoclingCoreVersion.get()}@tar.gz")
  )
  from(tarTree(archive.elements.map { it.single() })) {
    include(goldenDocuments.get().map { "*/tests/data/doc/$it" })
    eachFile { relativePath = RelativePath(true, *relativePath.segments.drop(4).toTypedArray()) }
    includeEmptyDirs = false
  }
  into(layout.buildDirectory.dir("docling-core-test-data/doc"))
}

val goldenSources = extractDoclingCoreTestData.map { it.destinationDir }

tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generateGoldenFiles") {
  description = "Runs generate_golden_files.py with the pinned docling-core, tabulate and wcwidth to write the Markdown/text export golden files."
  scriptName = "export/generate_golden_files.py"
  packages.put("docling-core", pinnedDoclingCoreVersion)
  packages.put("tabulate", providers.gradleProperty("tabulateVersion"))
  // tabulate pads wide (CJK) characters with wcwidth when wcwidth is installed, as it is in the Docling Serve image.
  packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
  inputFiles.from(goldenSources, goldenManifest)
  // Relative to the working directory of the runner (temporaryDir), so identical checkouts share one build cache key.
  val workingDirectory = temporaryDir
  arguments.addAll(goldenSources.map { listOf("--sources", it.relativeTo(workingDirectory).invariantSeparatorsPath) })
  arguments.addAll(goldenManifest.map { manifest ->
    listOf("--manifest", manifest.asFile.relativeTo(workingDirectory).invariantSeparatorsPath)
  })
  outputPath = "export/golden"
  outputDirectory = layout.buildDirectory.dir("generated/resources/goldenFiles")
  sourceSet = "test"
}

dependencies {
  compileOnly(platform(libs.jackson.bom))
  compileOnly(libs.jackson.annotations)
  compileOnly(libs.jackson.databind)
  compileOnly(libs.jackson2.databind)

  testImplementation(platform(libs.jackson.bom))
  testImplementation(libs.jackson.annotations)
  testImplementation(libs.jackson.databind)
  testImplementation(libs.jackson2.databind)
}
