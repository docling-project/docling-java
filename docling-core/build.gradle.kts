plugins {
  id("docling-java-shared")
  id("docling-release")
  id("docling-lombok")
  id("docling-native-image")
  id("docling-python-generator")
}

description = "Docling Core"

val generateWcWidthTablesData = tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generateWcWidthTablesData") {
  description = "Runs generate_wcwidth_tables.py with the pinned wcwidth to dump the Unicode width tables as JSON."
  scriptName = "wcwidth/generate_wcwidth_tables.py"
  packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
  arguments.addAll("--output", "{out}/wcwidth_tables.json")
  outputDirectory = layout.buildDirectory.dir("generated/data/wcwidthTables")
}

tasks.register<ai.docling.gradle.wcwidth.GenerateWcWidthTables>("generateWcWidthTables") {
  group = "build"
  description = "Renders the package-private WcWidthTables class from the generated wcwidth JSON."
  tablesJson = generateWcWidthTablesData.flatMap { it.outputDirectory.file("wcwidth_tables.json") }
  outputDirectory = layout.buildDirectory.dir("generated/sources/wcwidthTables/java/main")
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
