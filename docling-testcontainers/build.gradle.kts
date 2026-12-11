plugins {
  id("docling-java-shared")
  id("docling-generated-sources")
  id("docling-release")
  alias(libs.plugins.module.info)
}

description = "Testcontainers for Docling services"

extraJavaModuleInfo {
  automaticModule("org.testcontainers:testcontainers", "org.testcontainers")
  automaticModule("org.testcontainers:testcontainers-junit-jupiter", "org.testcontainers.junit.jupiter")
  automaticModule("org.rnorth.duct-tape:duct-tape", "org.rnorth.ducttape")
  automaticModule("org.rnorth.visible-assertions:visible-assertions", "org.rnorth.visibleassertions")
}

tasks.register<ai.docling.gradle.testcontainers.GenerateDoclingImageVersion>("generateDoclingImageVersion") {
  group = "build"
  description = "Generates the package-private DoclingServeImageVersion constant from the doclingServeTag Gradle property."
  doclingServeTag = providers.gradleProperty("doclingServeTag")
  outputDirectory = layout.buildDirectory.dir("generated/sources/doclingImageVersion/java/main")
}

tasks.withType<Test>().configureEach {
  val doclingServeTag = providers.gradleProperty("doclingServeTag")
  inputs.property("doclingServeTag", doclingServeTag)
  jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Ddocling.serve.tag=${doclingServeTag.get()}") })
}

dependencies {
  api(platform(libs.testcontainers.bom))
  api("org.testcontainers:testcontainers")
  api(libs.slf4j.api)
  testImplementation(platform(libs.jackson.bom))
  testImplementation(libs.jackson.databind)
  testImplementation(libs.testcontainers.junit.jupiter)
  testImplementation(libs.slf4j.simple)
  testImplementation(project(":docling-serve-client"))
}
