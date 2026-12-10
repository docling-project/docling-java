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

  testImplementation(gradleTestKit())
  testImplementation(platform(libs.junit.bom))
  testImplementation(libs.junit.jupiter)
  testImplementation(libs.assertj.core)
  testRuntimeOnly(libs.junit.platform)
}

gradlePlugin {
  plugins {
    register("generatedSources") {
      id = "docling-generated-sources"
      implementationClass = "ai.docling.gradle.generate.GeneratedSourcesPlugin"
    }

    register("pythonGenerator") {
      id = "docling-python-generator"
      implementationClass = "ai.docling.gradle.python.PythonGeneratorPlugin"
    }
  }
}

tasks.test {
  useJUnitPlatform()

  // The tests check the checksums of, and the TestKit fixture downloads, the uv version that the build uses.
  systemProperty("uvVersion", libs.versions.uv.get())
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
