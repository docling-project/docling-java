import ai.docling.gradle.export.registerDoclingCoreExportFixtures
import ai.docling.gradle.python.RunPythonGenerator
import ai.docling.gradle.wcwidth.GenerateWcWidthTables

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

val generateWcWidthTablesData = tasks.register<RunPythonGenerator>("generateWcWidthTablesData") {
  description = "Runs generate_wcwidth_tables.py with the pinned wcwidth to dump the Unicode width tables as JSON."
  scriptName = "wcwidth/generate_wcwidth_tables.py"
  packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
  outputPath = "wcwidth_tables.json"
  outputDirectory = layout.buildDirectory.dir("generated/data/wcwidthTables")
}

tasks.register<GenerateWcWidthTables>("generateWcWidthTables") {
  group = "build"
  description = "Renders the package-private WcWidthTables class from the generated wcwidth JSON."
  tablesJson = generateWcWidthTablesData.flatMap { it.outputFile }
  outputDirectory = layout.buildDirectory.dir("generated/sources/wcwidthTables/java/main")
}

tasks.register<RunPythonGenerator>("generateWcWidthCorpus") {
  description = "Runs generate_wcwidth_corpus.py with the pinned wcwidth to write the differential test corpus."
  scriptName = "wcwidth/generate_wcwidth_corpus.py"
  packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
  outputPath = "export/wcwidth_corpus.tsv"
  outputDirectory = layout.buildDirectory.dir("generated/resources/wcwidthCorpus")
  sourceSet = "test"
}

val pinnedDoclingCoreVersion = providers.gradleProperty("doclingCoreVersion")

tasks.named<Javadoc>("javadoc") {
  // The Javadoc of toMarkdown() and toText() names the docling-core version that the export matches.
  inputs.property("doclingCoreVersion", pinnedDoclingCoreVersion)
  (options as StandardJavadocDocletOptions).tags(
    "pythonExport:m:Python docling-core ${pinnedDoclingCoreVersion.get()}"
  )
}

val exportFixtures = registerDoclingCoreExportFixtures(pinnedDoclingCoreVersion)

tasks.register<RunPythonGenerator>("generateGoldenFiles") {
  description = "Runs generate_golden_files.py with the pinned docling-core, tabulate and wcwidth to write the Markdown/text export golden files."
  scriptName = "export/generate_golden_files.py"
  packages.put("docling-core", pinnedDoclingCoreVersion)
  packages.put("tabulate", providers.gradleProperty("tabulateVersion"))

  // tabulate pads wide (CJK) characters with wcwidth when wcwidth is installed, as it is in the Docling Serve image.
  packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
  inputFiles.from(exportFixtures.sources, exportFixtures.manifest)

  // Relative to the working directory of the runner (temporaryDir), so identical checkouts share one build cache key.
  val workingDirectory = temporaryDir
  arguments.addAll(exportFixtures.sources.map { listOf("--sources", it.relativeTo(workingDirectory).invariantSeparatorsPath) })
  arguments.addAll(exportFixtures.manifest.map { manifest ->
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
