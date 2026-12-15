plugins {
  `java`
  id("docling-java-shared")
  alias(libs.plugins.quarkus)
  id("docling-python-generator")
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
  implementation(project(":docling-core"))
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

val versionTesterJar = tasks.quarkusBuild.map {
  it.fastJar.resolve(io.quarkus.deployment.pkg.jar.FastJarFormat.QUARKUS_RUN_JAR)
}

// Metadata-only maintainer tasks. They run the Quarkus application's `serve-versions` subcommand, so the upstream file fetches go through the same
// retried CDI bean as the weekly run. They are not wired into any ordinary build task and do an upstream lookup on every invocation.
val rootPropertiesPath = rootProject.layout.projectDirectory.file("gradle.properties").asFile.absolutePath

fun registerServeVersionsTask(taskName: String, operation: String, taskDescription: String) =
  tasks.register<JavaExec>(taskName) {
    group = "docling serve versions"
    description = taskDescription
    classpath(versionTesterJar)
    systemProperty("quarkus.http.host-enabled", "false")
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

// The Java model parity check (#765): the JSON Schema of DoclingDocument at the docling-core version that doclingCoreVersion pins, which the
// application's `model-parity` subcommand compares with the classes of :docling-core. Neither task is wired into any ordinary build task.
// - checkDoclingModelParity is the strict local check: it fails on drift findings (notes alone don't fail it).
// - reportDoclingModelParity is what the weekly Version tests workflow runs: it succeeds with findings and fails only when the check itself fails. With
//   -PdoclingModelParity.createGithubIssue=true it also keeps the GitHub issue in step with the report (it needs GITHUB_TOKEN).
val pinnedDoclingCoreVersion = providers.gradleProperty("doclingCoreVersion")

val generateDoclingDocumentSchema = tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generateDoclingDocumentSchema") {
  description = "Runs generate_docling_document_schema.py with the pinned docling-core to write the JSON Schema of DoclingDocument."
  scriptName = "model/generate_docling_document_schema.py"
  packages.put("docling-core", pinnedDoclingCoreVersion)
  outputPath = "DoclingDocument.json"
  outputDirectory = layout.buildDirectory.dir("generated/data/doclingDocumentSchema")
}

val modelParityResult = layout.buildDirectory.file("reports/model-parity/model-parity.json")

fun registerModelParityTask(taskName: String, taskDescription: String, reportOnly: Boolean) =
  tasks.register<JavaExec>(taskName) {
    group = "verification"
    description = taskDescription
    classpath(versionTesterJar)
    systemProperty("quarkus.http.host-enabled", "false")
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
    // Locals, so the argument provider captures no script object (configuration cache).
    val schema = generateDoclingDocumentSchema.flatMap { it.outputFile }
    val version = pinnedDoclingCoreVersion
    val report = layout.buildDirectory.file("reports/model-parity/model-parity.md")
    val result = modelParityResult
    val metadataOutput = providers.gradleProperty("doclingModelParity.metadataOutput")
    inputs.file(schema)
    argumentProviders.add(CommandLineArgumentProvider {
      listOf(
        "model-parity",
        "--schema", schema.get().asFile.absolutePath,
        "--docling-core-version", version.get(),
        "--report-output", report.get().asFile.absolutePath,
        "--result-output", result.get().asFile.absolutePath
      ) + (if (reportOnly) listOf("--report-only") else listOf()) + (if (reportOnly && metadataOutput.isPresent) listOf("--metadata-output", metadataOutput.get()) else listOf())
    })
  }

registerModelParityTask(
  "checkDoclingModelParity",
  "Compares the Java model in :docling-core with the JSON Schema of DoclingDocument at doclingCoreVersion and fails on drift findings.",
  false
)

registerModelParityTask(
  "reportDoclingModelParity",
  "Writes the model parity report for doclingCoreVersion and succeeds with findings; fails only if the check itself fails.",
  true
)

// Publishes the result that reportDoclingModelParity saved (or the file given with -PdoclingModelParity.result) to the GitHub tracker issue. It doesn't
// generate the schema or compare the model again, and it's the only parity task that needs GITHUB_TOKEN.
tasks.register<JavaExec>("publishDoclingModelParity") {
  group = "verification"
  description = "Opens, updates or closes the model parity GitHub issue from a saved model parity result; needs GITHUB_TOKEN."
  classpath(versionTesterJar)
  systemProperty("quarkus.http.host-enabled", "false")
  javaLauncher = javaToolchains.launcherFor(java.toolchain)
  val result = providers.gradleProperty("doclingModelParity.result").orElse(modelParityResult.map { it.asFile.absolutePath })
  argumentProviders.add(CommandLineArgumentProvider {
    listOf("model-parity-publish", "--result", result.get())
  })
}
