plugins {
  id("org.cyclonedx.bom")
}

tasks.named("cyclonedxDirectBom") {
  group = "build"
  description = "Generates a per-project CycloneDX Software Bill of Materials (SBOM)"
}

tasks.withType<org.cyclonedx.gradle.CyclonedxDirectTask>().configureEach {
  // The uv archive of the docling-python-generator plugin runs at build time only; it isn't part of, or a dependency of, the published artifact.
  skipConfigs.add("uvTool.*")
}
