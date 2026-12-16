# AGENTS.md

Guidance for coding agents (Claude Code, Codex, Copilot, and others) working in this repository. Human contributors should also read [CONTRIBUTING.md](CONTRIBUTING.md).

## Project overview

`docling-java` is the Java API for [Docling](https://github.com/docling-project) and [Docling Serve](https://github.com/docling-project/docling-serve). It is published to Maven Central under the `ai.docling` group.

- Multi-module Gradle build (Kotlin DSL). Convention plugins live in `buildSrc/`.
- Java 17 is the baseline (`java.version=17` in `gradle.properties`). CI builds against 17, 21, 25 and 27.
- The project version is read from `.github/project.yml` (`release.current-version`). Never set or bump a version in a build file.
- The default Docling Serve image tag (`doclingServeTag`) and the tracked Python package list (`doclingServeTrackedPackages`) live in the root `gradle.properties` and are edited by hand. The `<name>Version` lines between the `# BEGIN generated` and `# END generated` markers are generated: never edit them or the markers. That includes `doclingServePythonVersion` (the Python minor from the tag's `.python-version`) and `pythonVersion` (the newest patch of it that the pinned `uv` can download on every platform). Never set either by hand, and rerun the refresh task after bumping `uv` in `gradle/libs.versions.toml`. After changing the tag or the list, run `./gradlew --no-daemon :docling-version-tests:refreshDoclingServeVersions` (Gradle on JDK 21+) and commit `gradle.properties`. Read a version with `providers.gradleProperty("<name>Version")`. `DoclingServeContainerConfig.DOCLING_IMAGE_VERSION` is generated from `doclingServeTag`; never put a literal back.
- All dependency versions live in the version catalog `gradle/libs.versions.toml`. Reference dependencies as `libs.*` and never hardcode a version in `build.gradle.kts`.

## Repository layout

Gradle project names do not always match directory paths. Always address a project by its Gradle name, e.g. `:docling-serve-client:test`.

| Directory | Gradle project | Purpose |
|---|---|---|
| `docling-core` | `:docling-core` | Java model mirroring the [docling-core](https://github.com/docling-project/docling-core) Python library (`DoclingDocument` and friends). |
| `docling-serve/docling-serve-api` | `:docling-serve-api` | Framework-agnostic API interfaces, request/response types and the client SPI. |
| `docling-serve/docling-serve-client` | `:docling-serve-client` | Reference implementation using `java.net.http.HttpClient` with Jackson 2 or 3. |
| `docling-testcontainers` | `:docling-testcontainers` | `DoclingServeContainer` for running Docling Serve in tests. Its default image tag is generated from `doclingServeTag` in the root `gradle.properties`. |
| `docling-bom` | `:docling-bom` | Maven BOM aligning all published modules. |
| `docling-testing/docling-native-tests` | `:docling-native-tests` | GraalVM Native Image serialization and client smoke tests (not published). |
| `docling-testing/docling-version-tests` | `:docling-version-tests` | Quarkus/Picocli CLI that checks compatibility across Docling Serve image versions, maintains the pinned tag, the Python versions and the locked package versions in the root `gradle.properties`, and compares the Java model with docling-core's `DoclingDocument` JSON Schema (not published). **Only included when Gradle runs on JDK 21+.** |
| `docs` | `:docs` | MkDocs Material documentation site. |
| `test-report-aggregation` | `:test-report-aggregation` | Aggregated JaCoCo and JUnit reports. |
| `buildSrc` | `:buildSrc` | Convention plugins, custom tasks such as the build-time Python generators ([guide](buildSrc/README.md)), and custom Spotless steps (has its own tests). |

## Build and test commands

Always pass `--no-daemon`.

```bash
# Full build (compile, test, Javadoc, Spotless)
./gradlew --no-daemon build

# Build or test one module (preferred while developing)
./gradlew --no-daemon :docling-serve-client:build
./gradlew --no-daemon :docling-serve-client:test

# Run a single test class or method
./gradlew --no-daemon :docling-serve-client:test --tests "ai.docling.serve.client.DoclingServeJackson3ClientTests"
./gradlew --no-daemon :docling-core:test --tests "ai.docling.core.DoclingDocumentTests.shouldBuildEmptyDocument"

# Build against a different Java version (toolchains are downloaded automatically)
./gradlew --no-daemon -Pjava.version=21 :docling-serve-client:build

# Formatting
./gradlew --no-daemon spotlessCheck
./gradlew --no-daemon spotlessApply

# Docling Serve version metadata in the root gradle.properties (needs Gradle on JDK 21+; each does an upstream uv.lock lookup)
./gradlew --no-daemon :docling-version-tests:refreshDoclingServeVersions
./gradlew --no-daemon :docling-version-tests:verifyDoclingServeVersions

# Java model parity with docling-core's DoclingDocument schema at doclingCoreVersion (Gradle on JDK 21+; writes docling-testing/docling-version-tests/build/reports/model-parity/model-parity.md)
# Strict local check: fails on drift findings (notes alone don't fail it)
./gradlew --no-daemon :docling-version-tests:checkDoclingModelParity
# Weekly report: succeeds with findings, fails only if the check itself fails
./gradlew --no-daemon :docling-version-tests:reportDoclingModelParity
# Check the real report and metadata without publishing (use a fresh metadata file)
./gradlew --no-daemon -PdoclingModelParity.metadataOutput="$(mktemp)" :docling-version-tests:modelParitySmokeTest

# Tests for the build logic (not run by `build`)
./gradlew --no-daemon :buildSrc:test

# Docs site and aggregated reports
./gradlew --no-daemon :docs:build
./gradlew --no-daemon :test-report-aggregation:check

# Native Image smoke tests (requires GraalVM via GRAALVM_HOME or JAVA_HOME; Jackson version 2 or 3)
./gradlew --no-daemon -Pjava.version=25 -PnativeTestJacksonVersion=3 \
  :docling-native-tests:test :docling-native-tests:nativeRun :docling-native-tests:nativeClientTest
```

Tests in `docling-serve-client` and `docling-testcontainers` start a real Docling Serve container through Testcontainers and need a container runtime (Docker or Podman). The image is large; the first pull can be slow. Tests in `docling-core`, `docling-serve-api` and `docling-version-tests` need no container runtime. The version-compatibility CLI itself does start Docling Serve containers when it runs.

## Architecture

### SPI for client discovery

`DoclingServeApi.builder()` returns a `DoclingServeApiBuilder` that collects an immutable `DoclingServeApiConfig`. `build()` uses `java.util.ServiceLoader` to discover a `DoclingServeApiProvider` and calls `create(config)`.

- Exactly one provider must be on the classpath. Zero or more than one throws `IllegalStateException`.
- Providers declare options they cannot honor through `unsupportedOptions()`.
- **Adding a client option:** add it to `DoclingServeApiConfig` (a constant in `ALL_OPTIONS`, an accessor and a builder setter). `DoclingServeApiConfigTests` guards this.
- Every `DoclingServeApi` implements the abstract `config()`, which must report the effective value of every option. Use `api.config().toBuilder()` to copy the shared settings through the provider.
- `docling-serve-client` registers `DoclingServeClientProvider`.

`DoclingServeApi` extends `DoclingServeHealthApi`, `DoclingServeConvertApi`, `DoclingServeChunkApi`, `DoclingServeClearApi` and `DoclingServeTaskApi`. In `docling-serve-client`, the abstract `DoclingServeClient` holds all HTTP logic and `DoclingServeJackson2Client` / `DoclingServeJackson3Client` supply the JSON mapping.

### Dual Jackson support

Jackson 2 (`com.fasterxml.jackson`) and Jackson 3 (`tools.jackson`) are both supported through parallel implementations.

- Jackson is `compileOnly` in production code. It must never become a transitive `api` dependency; consumers bring their own.
- Annotate models with `com.fasterxml.jackson.annotation.*` (`@JsonProperty`, `@JsonInclude`, `@JsonSetter`, ...), which work with both versions.
- Use `tools.jackson.*` only for Jackson 3-specific wiring, such as `@tools.jackson.databind.annotation.JsonDeserialize`.

### Java modules (JPMS)

Every published Java library (`docling-core`, `docling-serve-api`, `docling-serve-client`, `docling-testcontainers`) has a `module-info.java`; `docling-bom` is a POM-only platform and has none. When you add a package to a library module, export it there. Jackson and Lombok are `requires static`.

### Native Image metadata

`docling-core` and `docling-serve-api` apply `docling-native-image`, which generates GraalVM reachability metadata into `META-INF/native-image/ai.docling/<project>` at build time. `docling-native-tests` verifies it with `--exact-reachability-metadata`. New model types are picked up automatically; packages that must be skipped go in the module's `nativeImageMetadata { excludePackages(...) }` block, and single classes (such as the generated `WcWidthTables`) in `excludeClasses(...)`.

## Convention plugins (`buildSrc/src/main/kotlin`)

| Plugin | What it does |
|---|---|
| `docling-shared` | Sets group and version from `.github/project.yml`. |
| `docling-java-shared` | `java-library`, JaCoCo, Spotless, JUnit Jupiter + AssertJ, JSpecify as `api`, parallel test forks, verbose test logging, Javadoc and sources jars. |
| `docling-lombok` | Applies `io.freefair.lombok`; temporarily renames `module-info.java` during `delombok`. |
| `docling-native-image` | Generates Native Image reachability metadata (see above). |
| `docling-generated-sources` | Adds the `outputDirectory` of any `GeneratedSourceRoot` task (`sourceSet`, `outputKind`) to that source set as a Java or resources root, so build scripts need no `sourceSets` block. |
| `docling-python-generator` | Runs Python scripts at build time through `RunPythonGenerator` with a checksum-verified, Gradle-provisioned `uv` (unpacked once per machine by the `ExtractUv` artifact transform) and a uv-managed CPython (see "Build-time Python generators"). Adds a `pythonScripts` directory set (`src/<source set>/scripts`) to every source set. Applies `docling-generated-sources`. |
| `docling-release` | `maven-publish` setup for Maven Central (released with JReleaser, `jreleaser.yml`). |
| `docling-sbom` | CycloneDX SBOM per module. Leaves out the `uvTool*` configurations, which hold a build tool, not a dependency. |

`docling-generated-sources` and `docling-python-generator` are binary plugins (classes registered in `buildSrc/build.gradle.kts` under `gradlePlugin {}`), not precompiled script plugins, so that they can be unit tested with `ProjectBuilder` and TestKit.

Custom Spotless steps live in `buildSrc/src/main/kotlin/ai/docling/gradle/spotless/` (`BlankLinesAroundBlockStatements`, `CompoundExpressionParentheses`), with tests in `buildSrc/src/test/kotlin`.

## Build-time Python generators

`docling-core` generates `WcWidthTables` (a package-private Java class) and the `wcwidth_corpus.tsv` test resource on every build from the `wcwidth` package pinned by `wcwidthVersion`. It also generates the Markdown/text export golden files (`export/golden`, `generateGoldenFiles`) from `doclingCoreVersion`, `tabulateVersion` and `wcwidthVersion`, with the docling-core test documents resolved by Gradle. The Javadoc of `toMarkdown()`/`toText()` names `doclingCoreVersion` through a custom `@pythonExport` tag (an input of the `javadoc` task). `docling-version-tests` generates the JSON Schema of docling-core's `DoclingDocument` (`generateDoclingDocumentSchema`) for the model parity check. The strict check, reporting task and `modelParitySmokeTest` run it. The weekly workflow uses reporting mode. Nothing generated is checked in, and a `wcwidthVersion` bump in the weekly Docling Serve PR regenerates both and reruns the tests.

Prerequisites: only network access to GitHub (the `uv` archive, and the docling-core source archive for the export golden files) and PyPI/python-build-standalone on a cold run. No host Python and no extra JDK. The task runs `uv` from a checksum-verified Gradle download, with only managed Pythons, and ignores the user site directory, `GITHUB_TOKEN`, `GH_TOKEN`, `PYTHON*`, `VIRTUAL_ENV`, `CONDA_PREFIX` and most `UV_*` variables (mirror, TLS, timeout and offline settings are kept). Its cache is `~/.gradle/caches/docling-uv/<uv version>/` (override with `docling.python.cacheDir`; `cleanPythonCache` deletes it).

- **Supported platforms:** macOS, Windows and glibc-based Linux, on x86_64 and aarch64 (musl is detected from the C library the Gradle JVM loaded, so a glibc host with musl installed still counts as glibc). On any other platform (musl Linux such as Alpine, ppc64le, s390x, riscv64, FreeBSD) only the generator tasks fail, with a message naming the platform; configuring the build and tasks that don't need Python still work. The platform list in `UvRelease` and `uv-checksums.properties` (buildSrc) must match `PythonDownloads.REQUIRED_PLATFORMS` (`docling-version-tests`).
- **Cold builds:** compiling `docling-core` runs only the `wcwidth` generator, so it downloads `uv`, a managed CPython and `wcwidth` (about 100 MB on disk, cached in `~/.gradle/caches/docling-uv`). Running the export tests also runs `generateGoldenFiles`, which downloads the docling-core source archive (about 82 MiB, into Gradle's cache; only the 13 documents of `golden_sources.tsv`, about 9.6 MB, are extracted) and installs docling-core, tabulate and wcwidth with their dependencies; the uv cache then grows to about 300 MB.
- **Offline and hermetic builds:** with `--offline`, Gradle passes `UV_OFFLINE=1` to uv, so a warm cache works and a cold one fails clearly. Compiling needs the `uv` archive and a uv cache seeded by the `wcwidth` generator. Running the tests (`:docling-core:test`) offline needs both Gradle's cached docling-core source archive (Gradle cache) and uv's cached interpreter and packages (uv cache): run `:docling-core:test` once with network access and copy `~/.gradle/caches/` (or point `docling.python.cacheDir` at a prepared directory). Behind a mirror, `UV_INDEX_URL`/`UV_DEFAULT_INDEX` and `UV_PYTHON_INSTALL_MIRROR` are passed through to uv.
- **Line endings:** `.gitattributes` keeps `*.py` LF on every checkout, and the script inputs use `@NormalizeLineEndings`, so the build cache keys are the same on every OS. It also keeps `docling-core`'s export fixtures (`src/test/resources/export/**`) LF, because the export tests compare them byte for byte with the serializer's LF output; add an `eol=lf` rule for any new golden files that run on Windows.

### How to add a build-time Python generator

**Read [buildSrc/README.md](buildSrc/README.md#build-time-python-generators) first.** It is the full guide: how a generator runs, the script contract, every `RunPythonGenerator` property, renderers, a sketch for golden files with input data (#851), and troubleshooting. The steps below are the summary. The wcwidth generators in `docling-core/build.gradle.kts` are the worked example.

1. Write the script under `src/<source set>/scripts/<use case>/`. It takes `--output <path>` and writes data only (JSON, TSV). Don't repeat the version check; `bootstrap.py` fails the task if an installed package differs from its pin.
2. Pin the package in the generated block of `gradle.properties` by adding it to `doclingServeTrackedPackages` and running the refresh task, so it matches Docling Serve's `uv.lock`. Read it with `providers.gradleProperty("<name>Version")`.
3. Register one `RunPythonGenerator` task: `scriptName` (a path inside the `scripts` directory, not a pattern), `packages.put("<name>", <version provider>)`, `outputPath` (relative to `outputDirectory`), `outputDirectory` under `build/generated/...` and of its own, and `sourceSet = "test"` if the output only feeds tests. Add `arguments` or `inputFiles` when needed. Applying `docling-python-generator` and setting `sourceSet` is all the wiring a resources root needs.
4. For generated Java, add a renderer task that implements `GeneratedSourceRoot` and takes the JSON from the generator task through its `outputFile` (`tablesJson = generateWcWidthTablesData.flatMap { it.outputFile }`; see `GenerateWcWidthTables`, with unit tests in `buildSrc`). Python emits data and Kotlin renders the source. Default `generatedBy` to the task's `path`. If the class is internal, add it to `nativeImageMetadata { excludeClasses(...) }`.
5. Every generated Java source carries the fully qualified `@javax.annotation.processing.Generated(value = "<task path>", comments = "<input, e.g. wcwidth 0.9.5>")` and no imports. The module needs `requires static java.compiler;` in `module-info.java`.
6. Don't hand-set `pythonVersion`; the weekly refresh writes it, and the task fails when its minor differs from `doclingServePythonVersion`.

## Code conventions

### Formatting (enforced by Spotless)

- Spotless uses `ratchetFrom("origin/main")`, so only files changed relative to `origin/main` are checked. Run `spotlessApply` before committing; CI fails on violations.
- Eclipse formatter config: `.spotless/eclipse-java-formatter.xml`. Indent with 2 spaces (4 for continuation), max line length 180 (`.editorconfig`).
- Import order (`.spotless/import-order.txt`): static imports, then `java`, `javax`, `jakarta`, `org`, `com`, `ai`, then everything else, each group separated by a blank line. Unused imports are removed.
- Statements with a braced body (`if`, `for`, `while`, `do`, `try`, `switch`, `synchronized`, nested blocks) are separated from surrounding statements by a blank line, except at the start or end of the enclosing block.
- Comparisons and `instanceof` checks used as operands of `&&`/`||`, or as ternary conditions, are wrapped in parentheses. A ternary whose condition combines predicates with `&&`/`||` gets the whole condition wrapped:

  ```java
  if ((index >= 0) && (index < size)) { ... }
  var value = ((item != null) && enabled) ? item : fallback;
  var other = enabled ? item : fallback;  // simple condition stays as written
  ```

- Formatting inside Javadoc comments (such as HTML list indentation) is preserved; block and line comments are not reformatted either.
- LF line endings, no trailing whitespace, final newline in every file.

### Model types and Lombok

`docling-core` and `docling-serve-api` use Lombok. The standard immutable value type is:

```java
@lombok.Builder(toBuilder = true)
@lombok.Getter
@lombok.ToString
@lombok.extern.jackson.Jacksonized
public class MyType {
  @Nullable
  private String optionalField;

  @lombok.Singular
  private List<String> items;
}
```

Use `@lombok.Singular` on collection fields. Each Lombok module has a `src/lombok.config`; do not remove it.

### Nullability

Use JSpecify. Everything is non-null by default; annotate with `org.jspecify.annotations.Nullable` where `null` is allowed.

### Enums

Add new enum constants at the end of the enum, never in the middle or in alphabetical order, so the ordinals of existing constants don't change. Consumers can depend on `ordinal()`, `compareTo` and `EnumSet`/`EnumMap` order.

### Javadoc

All public types and methods need Javadoc. The build runs `-Xdoclint:syntax,html` but does not fail on Javadoc errors (`isFailOnError = false`); treat warnings as errors anyway.

### Dependencies

- Add versions only to `gradle/libs.versions.toml`.
- When adding a new published module, add it to `docling-bom/build.gradle.kts`.
- Check for security advisories before introducing a new library.

## Testing conventions

- JUnit Jupiter and AssertJ only. Do not add other test or assertion libraries. Prefer fluent, chained AssertJ assertions.
- WireMock mocks HTTP in `docling-serve-client` tests; Testcontainers (`DoclingServeContainer`) runs a real Docling Serve.
- Name test classes `*Tests.java` (e.g. `DoclingServeJackson3ClientTests`). The `*Test` suffix is used only by the native smoke-test entry points in `docling-native-tests`.
- Any change to a request or response type in `docling-core` or `docling-serve-api` (a new field, type or enum constant) needs tests in `docling-serve-client`'s `AbstractDoclingServeClientTests`. `DoclingServeJackson2ClientTests` and `DoclingServeJackson3ClientTests` both extend it, so the change is exercised end to end with both Jackson versions. Add the test to the matching nested class (`ConvertTests`, `ChunkTests`, `TaskTests`, ...). Unit tests in the owning module alone are not enough.
- Tests must pass on every Java version in the CI matrix. If a test you didn't touch fails, assume your change broke it.

## Documentation

- The documentation site is MkDocs Material in `docs/src/doc/docs/` (`index.md`, `getting-started.md`, `core.md`, `docling-serve/*.md`, `testcontainers.md`, `testing.md`, `whats-new.md`). `{{ gradle.project_version }}` and similar variables are substituted by the `:docs` build.
- When you change public behavior or add API, update the relevant page and add an entry under the current version in `docs/src/doc/docs/whats-new.md`.
- Keep `README.md`, `CONTRIBUTING.md` and this file accurate when you change build commands, modules or conventions. `CLAUDE.md` only imports this file. `.github/copilot-instructions.md` points here and repeats a short review checklist, so keep that checklist consistent with this file.

## Commits and pull requests

- Follow [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/) for **every** commit message and PR title. `.github/semantic.yml` checks both.
  - Types: `feat`, `fix`, `docs`, `style`, `refactor`, `test`, `build`, `ci`, `chore`, `revert`.
  - Scopes (optional, only these): `api`, `client`, `testcontainers`, `deps`, `core`, `build`. Any other scope, such as `serve-client`, fails the check; omit the scope instead.
  - Examples: `feat(client): add retry support`, `fix(core): handle empty text in DoclingDocument`, `build: enforce blank lines around block statements`, `chore(deps): bump jackson to 2.18.3`.
- Never put issue-closing keywords (`fix`/`fixes`/`close`/`closes`/`resolve`/`resolves`, any tense) in a commit subject or PR title, apart from the `fix:` type prefix. Put issue references (`Fixes #123`) at the end of the commit body or in the PR body.
- Every commit needs a DCO sign-off: `git commit -s`.
- Keep commits focused on one issue. Squash fixup commits before merge (the project uses merge commits).
- Branch from `main`. Contributions come through pull requests from forks.

## CI (`.github/workflows`)

| Workflow | Trigger | Purpose |
|---|---|---|
| `build.yml` | push/PR to `main` | Builds each module on Java 17/21/25/27, runs `:buildSrc:test` and `:docling-core:test` (the Python generators) on Linux x86_64 and aarch64, macOS and Windows (gated by the required `buildsrc-test` check), native tests (Jackson 2 and 3) on PRs, runs the version tester’s `modelParitySmokeTest` on Java 25 and builds the docs. |
| `spotless.yml` | PR to `main` | `spotlessCheck` on Java 25. |
| `verify-docling-serve-versions.yml` | PR to `main` / manual | Verifies the generated Docling Serve versions (Python and tracked packages) against upstream when `gradle.properties`, the `uv` version or its checksums changed (no-op otherwise, safe as a required check). |
| `test-reporting.yml` | after `build.yml` | Publishes test and coverage reports. |
| `docs.yml` | push to `main`, release | Publishes the docs site to GitHub Pages. |
| `release.yml` | merged PR changing `.github/project.yml` | Releases to Maven Central with JReleaser. |
| `version-tests.yml` | weekly / manual | Runs `docling-version-tests` against Docling Serve image tags and opens PRs for the compatibility report and for changes to the Docling Serve version properties. A separate `model-parity` job checks `main` with its pinned `doclingCoreVersion` and keeps one `[Docling Core Model Parity]` issue in step while drift findings or notes remain; findings only warn, but a failed schema generation, check or issue update fails the job. |
| `dependabot-automerge.yml`, `dependency-submission.yml` | Dependabot / push | Dependency automation. |

## Gotchas

- **`delombok` and `module-info.java`:** the Lombok plugin cannot process `module-info.java`, so `docling-lombok` renames it to `module-info.java.bak` during `delombok` and restores it afterward. Do not remove this workaround. If a build is interrupted and a `.bak` file is left behind, restore it.
- **`:docling-version-tests` is missing on JDK 17:** Quarkus needs Java 21+ at configuration time, so `settings.gradle.kts` includes the project only on JDK 21+. Run Gradle itself on JDK 21+ to build it.
- **Configuration cache is on** (`org.gradle.configuration-cache=true`). Build logic must be configuration-cache compatible: use providers and lazy task configuration, and don't read project state at execution time.
- **`verify-docling-serve-versions` fails on a PR:** the generated versions in `gradle.properties` don't match the tag's `uv.lock` and `.python-version`, or the Python patch that the pinned `uv` can download. Run the refresh task and commit the result; don't hand-edit the values. The step's log lists each difference. If the refresh itself fails in `docling-core`'s Python generators because the generated values are missing or inconsistent, rerun it with the `-P` override that the error message gives (see the troubleshooting table in [buildSrc/README.md](buildSrc/README.md#troubleshooting)).
- **`DoclingServeImageVersion` cannot be resolved in the IDE:** it is generated into `docling-testcontainers/build/generated/sources/doclingImageVersion` by `:docling-testcontainers:generateDoclingImageVersion`. Run `./gradlew --no-daemon :docling-testcontainers:compileJava` once after a fresh clone or a clean.
- **`WcWidthTables` cannot be resolved in the IDE:** it is generated into `docling-core/build/generated/sources/wcwidthTables` by `:docling-core:generateWcWidthTables`. Run `./gradlew --no-daemon :docling-core:compileJava` once after a fresh clone or a clean. The first run downloads `uv` and a CPython (about 100 MB on disk).
- **Container runtime:** Testcontainers tests fail without Docker or Podman. If the image pull times out, raise `TESTCONTAINERS_PULL_TIMEOUT` (CI uses 600 seconds).
- **Unknown enum values:** upstream enums such as `FailureCategory` are extensible. The default mappers in `docling-serve-client` read unknown values as `UNKNOWN`; keep that behavior when adding enums mirrored from Docling Serve.
