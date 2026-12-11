plugins {
  `java`
  id("docling-java-shared")
  alias(libs.plugins.quarkus)
}

dependencies {
  implementation(enforcedPlatform(libs.quarkus.bom))
  implementation("io.quarkus:quarkus-picocli")
  implementation("io.quarkus:quarkus-config-yaml")
  implementation("io.quarkus:quarkus-arc")
  implementation("io.quarkus:quarkus-info")
  implementation("io.quarkus:quarkus-rest-client-jackson")
  implementation("io.quarkus:quarkus-qute")
  implementation("io.quarkus:quarkus-smallrye-fault-tolerance")
  implementation(libs.semver4j)
  implementation(libs.tomlj)
  implementation(libs.assertj.core)
  implementation(libs.quarkus.github.api)
  implementation(project(":docling-serve-client"))
  implementation(project(":docling-testcontainers"))

  compileOnly(libs.quarkus.wiremock)

  testImplementation("io.quarkus:quarkus-junit")
  testImplementation("io.quarkus:quarkus-junit-mockito")
  testImplementation(libs.quarkus.wiremock.test)
  testImplementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310")
}

java {
  toolchain {
    languageVersion = JavaLanguageVersion.of(
      providers.gradleProperty("java.version").get().toInt().coerceAtLeast(21)
    )
  }
}

tasks.withType<Test> {
  systemProperty("java.util.logging.manager", "org.jboss.logmanager.LogManager")
  jvmArgs("--add-opens", "java.base/java.lang=ALL-UNNAMED")
}

tasks.withType<JavaCompile> {
  options.encoding = "UTF-8"
  options.compilerArgs.add("-parameters")
}

// Metadata-only maintainer tasks. They run the Quarkus application's `serve-versions` subcommand, so the upstream file fetches go through the same
// retried CDI bean as the weekly run. They are not wired into any ordinary build task and do an upstream lookup on every invocation.
val rootPropertiesPath = rootProject.layout.projectDirectory.file("gradle.properties").asFile.absolutePath

fun registerServeVersionsTask(taskName: String, operation: String, taskDescription: String) =
  tasks.register<JavaExec>(taskName) {
    group = "docling serve versions"
    description = taskDescription
    dependsOn(tasks.named("quarkusBuild"))
    classpath(layout.buildDirectory.file("quarkus-app/quarkus-run.jar"))
    mainClass = "io.quarkus.bootstrap.runner.QuarkusEntryPoint"
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
    // The uv release that the build-time Python generators download Python with decides the newest patch the generated pythonVersion may name.
    args("serve-versions", operation, "--properties-file", rootPropertiesPath, "--uv-version", libs.versions.uv.get())
  }

registerServeVersionsTask(
  "refreshDoclingServeVersions",
  "refresh",
  "Rewrites the generated Python and package versions in the root gradle.properties for the current doclingServeTag."
)

registerServeVersionsTask(
  "verifyDoclingServeVersions",
  "verify",
  "Fails if the generated Python and package versions in the root gradle.properties differ from the current doclingServeTag's upstream files."
)
