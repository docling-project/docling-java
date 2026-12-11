plugins {
  id("docling-java-shared")
  id("docling-release")
  id("docling-lombok")
  id("docling-native-image")
  id("docling-python-generator")
}

description = "Docling Core"

nativeImageMetadata {
  // Generated, package-private constants holders: WcWidth reads its arrays directly, the Javadoc reads the version, and nothing reflects on either.
  excludeClasses("ai.docling.core.WcWidthTables", "ai.docling.core.DoclingCoreVersion")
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

tasks.register<ai.docling.gradle.export.GenerateDoclingCoreVersion>("generateDoclingCoreVersion") {
  group = "build"
  description = "Generates the package-private DoclingCoreVersion constant, which the Javadoc of the Markdown/text export names, from the doclingCoreVersion Gradle property."
  doclingCoreVersion.set(pinnedDoclingCoreVersion)
  outputDirectory = layout.buildDirectory.dir("generated/sources/doclingCoreVersion/java/main")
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

val doclingCoreSourceArchiveDependencies = configurations.dependencyScope("doclingCoreSourceArchive") {
  withDependencies {
    pinnedDoclingCoreVersion.orNull?.let { add(project.dependencies.create("docling-project.docling-core:docling-core-sources:$it@tar.gz")) }
  }
}
val doclingCoreSourceArchive = configurations.resolvable("doclingCoreSourceArchiveFiles") {
  extendsFrom(doclingCoreSourceArchiveDependencies.get())
  isTransitive = false
}

val extractDoclingCoreTestData = tasks.register<ai.docling.gradle.export.ExtractDoclingCoreTestData>("extractDoclingCoreTestData") {
  description = "Extracts tests/data/doc from the source archive of docling-core at the tag of doclingCoreVersion."
  sourceArchive.from(doclingCoreSourceArchive)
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
  inputFiles.from(goldenSources)
  arguments.addAll(goldenSources.map { listOf("--sources", it.absolutePath) })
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
