plugins {
  id("docling-java-shared")
  id("docling-release")
  id("docling-lombok")
  id("docling-native-image")
  id("docling-python-generator")
}

description = "Docling Core"

nativeImageMetadata {
  // A generated, package-private constants holder: WcWidth reads its arrays directly and nothing reflects on it.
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
