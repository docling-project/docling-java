pluginManagement {
    repositories {
        // Fetch the GraalVM plugin marker and implementation directly, avoiding the Plugin Portal redirect.
        mavenCentral {
            content {
                includeGroupAndSubgroups("org.graalvm.buildtools")
            }
        }
        gradlePluginPortal()
    }
}

plugins {
    // Apply the foojay-resolver plugin to allow automatic download of JDKs
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "docling-java"
include("docling-bom", "docling-core", "docling-serve-api", "docling-serve-client", "docs", "docling-testcontainers", "test-report-aggregation", "docling-native-tests")

project(":docling-serve-api").projectDir = file("docling-serve/docling-serve-api")
project(":docling-serve-client").projectDir = file("docling-serve/docling-serve-client")
project(":docling-native-tests").projectDir = file("docling-testing/docling-native-tests")

// Quarkus 4 loads Java 21 classes while Gradle configures the project.
if (JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_21)) {
    include("docling-version-tests")
    project(":docling-version-tests").projectDir = file("docling-testing/docling-version-tests")
}
