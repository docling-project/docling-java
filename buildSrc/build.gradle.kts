plugins {
  `kotlin-dsl`
}

repositories {
  gradlePluginPortal()
  mavenCentral()
}

dependencies {
  implementation("org.yaml:snakeyaml:2.7")
  implementation(libs.cyclonedx.gradle)
  implementation(libs.javaparser.core)
  implementation(libs.lombok.gradle)
  implementation(libs.spotless.gradle)

  testImplementation(platform(libs.junit.bom))
  testImplementation(libs.junit.jupiter)
  testImplementation(libs.assertj.core)
  testRuntimeOnly(libs.junit.platform)
}

tasks.test {
  useJUnitPlatform()
}

// Read root gradle.properties
projectDir.parentFile
    .resolve("gradle.properties")
    .readLines()
    .forEach { line ->
      val pieces = line.split("=").map { it.trim() }
      project.extra[pieces.first()] = pieces.last()
    }

java {
  toolchain {
    languageVersion = JavaLanguageVersion.of(property("java.version").toString())
  }
}

kotlin {
  jvmToolchain {
    languageVersion = JavaLanguageVersion.of(property("java.version").toString())
  }
}
