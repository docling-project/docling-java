# Docling Version Tests

[![codecov](https://codecov.io/gh/docling-project/docling-java/branch/main/graph/badge.svg?flag=docling-version-tests)](https://codecov.io/gh/docling-project/docling-java/tree/main/docling-testing/docling-version-tests)

A [Quarkus](https://quarkus.io)-based command-line application for automated compatibility testing of the [`docling-serve-api`](../../docling-serve/docling-serve-api) client library against multiple versions of the [Docling Serve](https://github.com/docling-project/docling-serve) container image.

## Overview

This application automatically tests `docling-java` client compatibility by:

1. Fetching available Docker image tags from the [Docling Serve container registry](https://ghcr.io/docling-project/docling-serve)
2. Starting Docling Serve containers for each version tag
3. Executing conversion requests against each container
4. Validating responses and health checks
5. Generating detailed markdown reports
6. Optionally creating GitHub issues for failures

## Technologies

This application leverages the following frameworks and libraries:

### Core Framework

- **[Quarkus](https://quarkus.io)** - Supersonic Subatomic Java framework for building cloud-native applications

### Quarkus Extensions

| Extension                                                                   | Purpose                                                                    | Documentation                                                                                 |
|-----------------------------------------------------------------------------|----------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------|
| [Picocli](https://quarkus.io/guides/picocli)                                | Command-line interface framework with argument parsing and help generation | [Quarkus Picocli Guide](https://quarkus.io/guides/picocli)                                    |
| [Config YAML](https://quarkus.io/guides/config-yaml)                        | YAML-based configuration support (`application.yml`)                       | [Quarkus YAML Configuration](https://quarkus.io/guides/config-yaml)                           |
| [ArC](https://quarkus.io/guides/cdi-reference)                              | Dependency injection (CDI implementation)                                  | [Quarkus CDI Reference](https://quarkus.io/guides/cdi-reference)                              |
| [SmallRye Config](https://quarkus.io/guides/config-reference)               | Type-safe configuration mapping (`@ConfigMapping`)                         | [Quarkus Configuration Guide](https://quarkus.io/guides/config-reference)                     |
| [REST Client Jackson](https://quarkus.io/guides/rest-client)                | Reactive REST client with Jackson serialization (for registry API calls)   | [Quarkus REST Client Guide](https://quarkus.io/guides/rest-client)                            |
| [Qute](https://quarkus.io/guides/qute)                                      | Server-side template engine (generates markdown reports)                   | [Quarkus Qute Guide](https://quarkus.io/guides/qute)                                          |
| [SmallRye Fault Tolerance](https://quarkus.io/guides/smallrye-fault-tolerance) | Retries transient failures when reading an upstream `uv.lock` (`@Retry`, `@ExponentialBackoff`) | [Quarkus Fault Tolerance Guide](https://quarkus.io/guides/smallrye-fault-tolerance) |
| [JUnit 5](https://quarkus.io/guides/getting-started-testing)                | Testing framework with Quarkus extensions                                  | [Quarkus Testing Guide](https://quarkus.io/guides/getting-started-testing)                    |
| [WireMock](https://docs.quarkiverse.io/quarkus-wiremock/dev/index.html)     | HTTP mocking for integration tests                                         | [Quarkus WireMock Extension](https://docs.quarkiverse.io/quarkus-wiremock/dev/index.html)     |
| [GitHub API](https://docs.quarkiverse.io/quarkus-github-api/dev/index.html) | GitHub REST API client (for automated issue creation)                      | [Quarkus GitHub API Extension](https://docs.quarkiverse.io/quarkus-github-api/dev/index.html) |

### Additional Libraries

- **[AssertJ](https://assertj.github.io/doc/)** - Fluent assertions for validation and testing
- **[Docling Testcontainers](https://testcontainers.com/modules/docling/)** - Spins up ephemeral Docling Serve Docker containers for each version test
- **[Semver4j](https://github.com/vdurmont/semver4j)** - Semantic versioning parsing and filtering
- **[Tomlj](https://github.com/tomlj/tomlj)** - TOML parser used to read the `[[package]]` tables of Docling Serve's `uv.lock`
- **[SmallRye Mutiny](https://smallrye.io/smallrye-mutiny/)** - Reactive programming for parallel test execution

### Internal Dependencies

- [`docling-serve-client`](../../docling-serve/docling-serve-client) - Java HTTP client for Docling Serve API
- [`docling-testcontainers`](../../docling-testcontainers) - Testcontainers wrapper for Docling Serve
- [`docling-core`](../../docling-core) - Core Docling document model

## How It Works

### Architecture

![Architecture](https://www.plantuml.com/plantuml/proxy?cache=no&src=https://raw.githubusercontent.com/docling-project/docling-java/main/docling-testing/docling-version-tests/images/architecture.puml)

### Execution Flow

#### 1. Command Initialization (`VersionTestsCommand`)

The application starts via [Quarkus Picocli](https://quarkus.io/guides/picocli) integration. The [`VersionTestsCommand`](src/main/java/ai/docling/client/tester/VersionTestsCommand.java) class is annotated with `@Command` and implements `Callable<Integer>`. It defines CLI options:

- `-p, --parallelism`: Number of concurrent container tests (default: 1)
- `-i, --image`: Docker image to test (default: `docling-project/docling-serve`)
- `-r, --registry`: Container registry URL (default: `ghcr.io`)
- `-o, --output`: Results output directory (default: `results/`)
- `-t, --tags`: Explicit list of tags to test (fetches all if omitted)
- `-e, --exclude-tags-regex`: Regex pattern to exclude tags
- `-g, --create-github-issue`: Create GitHub issue on test failure (and a deduplicated metadata issue on candidate-tag lockfile lookup failures)
- `-c, --cleanup-container-images`: Remove Docker images after testing
- `--update-default-image` (negatable, default: `false`): Reconcile `doclingServeTag`, the Python versions and the tracked Python package versions in the root `gradle.properties` from the test results (official `ghcr.io/docling-project/docling-serve` image only)
- `--properties-file`: Path to the root `gradle.properties` file (required when `--update-default-image` is enabled)
- `--uv-version`: The uv release (`major.minor.patch`, such as `0.13.13`) that the build downloads Python with, normally the `uv` version of `gradle/libs.versions.toml` (required when `--update-default-image` is enabled). The newest Python patch release written to `gradle.properties` is the newest one that this uv can download on every supported platform.
- `--dry-run` (negatable, default: `false`): Compute and log the metadata update without modifying `--properties-file`, signaling PR eligibility, or opening a metadata GitHub issue
- `--metadata-output`: Path to append machine-readable `key=value` metadata update outputs (`metadata-status`, `current-tag`, `selected-tag`, `update-type`, `updated`, `dry-run`, `newer-failed-tags`) for CI workflow steps (for example, `--metadata-output "$GITHUB_OUTPUT"`)

#### 2. Tag Discovery (`GHCRClient`)

If `--tags` is not provided, the application queries the container registry:

1. **Authentication**: Calls the registry's token endpoint (`/token?scope=repository:{image}:pull`)
2. **Fetch Tags**: Paginates through `/v2/{image}/tags/list` (1000 tags per page)
3. **Filter Versions**: Extracts semantic version tags (e.g., `v1.13.0`) and excludes non-version tags
4. **Apply Exclusions**: Filters out tags matching `--exclude-tags-regex`

The `GHCRClient` is a Quarkus REST Client interface (`@RegisterRestClient`) with declarative HTTP methods.

#### 3. Parallel Testing (`TagsTester` + `WorkParallelizer`)

For each tag, the `TagsTester` service:

1. **Spin Up Container**: Creates a `DoclingServeContainer` (Testcontainers wrapper) for the specific tag
   ```java
   var containerConfig = DoclingServeContainerConfig.builder()
       .image("{registry}/{image}:{tag}")
       .startupTimeout(Duration.ofMinutes(5))
       .build();
   var doclingContainer = new DoclingServeContainer(containerConfig);
   doclingContainer.start();
   ```

2. **Health Check**: Validates the `/health` endpoint returns `{"status": "ok"}`

3. **Execute Conversion**: Sends a test conversion request
   - **Source**: `https://docling.ai` (via `HttpSource`)
   - **Output Formats**: Markdown, JSON, Text
   - **Options**: `abortOnError=true`, `includeImages=true`

4. **Assertions**: Uses AssertJ to validate:
   - Response is not null
   - No errors in response
   - All output formats (markdown, text, JSON) are non-empty
   - JSON content deserializes to `DoclingDocument`

5. **Capture Logs**: Retrieves container logs via `doclingContainer.getLogs()`

6. **Cleanup**: Optionally removes the Docker image to save disk space

7. **Record Result**: Stores outcome as `TagTestResult` (success or failure with stack trace)

Parallelization is achieved via **SmallRye Mutiny** (`Multi.transformToUniAndMerge`), distributing work across a fixed thread pool.

#### 4. Results Handling

Results are processed by two handlers (run in parallel via `WorkParallelizer`):

##### A. [**MarkdownFileResultsHandler**](src/main/java/ai/docling/client/tester/service/results/MarkdownFileResultsHandler.java)

Generates a comprehensive markdown report using **Qute templates**:

- **Template**: [`results.md`](src/main/resources/templates/results/results.md)
- **Output**: `{output-dir}/results-{timestamp}/results.md`
- **Content**:
  - Summary table with ✅/❌ icons per tag
  - Expandable detail sections for each tag:
    - Success/failure message
    - Full stack trace (if failed)
    - Container logs

##### B. [**GithubIssueResultsHandler**](src/main/java/ai/docling/client/tester/service/results/GithubIssueResultsHandler.java)

If `--create-github-issue` is enabled and at least one test fails:

1. Reads `GITHUB_TOKEN` from environment
2. Creates an issue in the configured repository (default: `docling-project/docling-java`)
3. Issue body contains the markdown report
4. Labels: `automation`, `area:docling-serve`

Configured via `@ConfigMapping`:
```yaml
docling-version-tester:
  github:
    issue-creation:
      issue-org: docling-project  # default
      issue-repo: docling-java    # default
```

### Configuration

The application uses **Quarkus Config** with YAML support ([`application.yml`](src/main/resources/application.yml)):

- **REST Client**: Configures the `github-container-registry` client base URL (`https://ghcr.io`)
- **WireMock**: Dev/test mode uses WireMock to mock registry responses
- **Logging**: Configures log levels for Testcontainers, Docker client, etc.
- **Profiles**:
  - `%dev,test`: Uses WireMock on `localhost`
  - `%no-wiremock`: Disables WireMock for real registry calls

- **Docling Serve repository client**: Reads `uv.lock` and `.python-version` of a Docling Serve tag via the `docling-serve-repository` REST client, configured with standard `quarkus.rest-client.docling-serve-repository.url` (default `https://raw.githubusercontent.com`). Both fetches share one retry policy (a class-level `@Retry`), which can be overridden with `quarkus.fault-tolerance."ai.docling.client.tester.versions.client.DoclingServeRepositoryClient".retry.*`.
- **uv repository client**: Reads uv's `crates/uv-python-managed/download-metadata.json` at the uv tag via the `uv-repository` REST client (`quarkus.rest-client.uv-repository.url`, default `https://raw.githubusercontent.com`; retries under `quarkus.fault-tolerance."ai.docling.client.tester.versions.client.UvRepositoryClient".retry.*`). The uv release comes from the required `--uv-version` option (`major.minor.patch`, validated). The Gradle tasks pass the `uv` version of `gradle/libs.versions.toml` and the weekly workflow reads the same value, so the tester and the build-time generators agree on it. There is no default.

### Testing

The application includes unit tests for:

- **Command Options**: Validates Picocli argument parsing ([`VersionTestsCommandOptionTests`](src/test/java/ai/docling/client/tester/VersionTestsCommandOptionTests.java))
- **Domain Models**: Tests `TagTestResult` serialization ([`TagTestResultTests`](src/test/java/ai/docling/client/tester/domain/TagTestResultTests.java))
- **GHCR Client**: Mocks registry API with WireMock ([`GHCRClientTests`](src/test/java/ai/docling/client/tester/client/ghcr/GHCRClientTests.java))
- **Version metadata**: Name normalization, `uv.lock` resolution, the generated properties block, and the refresh and verify service (`src/test/java/ai/docling/client/tester/versions/`). The retry behavior of the upstream file clients (503 twice then 200, a persistent 503, and a 404 without retry) is tested with WireMock ([`DoclingServeRepositoryClientTests`](src/test/java/ai/docling/client/tester/versions/client/DoclingServeRepositoryClientTests.java), [`UvRepositoryClientTests`](src/test/java/ai/docling/client/tester/versions/client/UvRepositoryClientTests.java)). The Python patch selection is tested in [`PythonDownloadsTests`](src/test/java/ai/docling/client/tester/versions/domain/PythonDownloadsTests.java).

Tests use:
- [**Quarkus JUnit**](https://quarkus.io/guides/getting-started-testing) (`@QuarkusTest`)
- [**Quarkus WireMock**](https://docs.quarkiverse.io/quarkus-wiremock/dev/index.html) for HTTP mocking
- [**AssertJ**](https://assertj.github.io/doc/) for fluent assertions

## Usage

Run Gradle with JDK 21 or later to include this module in the build.

### Development Mode (with live reload)

Run the CLI with specific arguments:
```bash
# Test specific tags
./gradlew :docling-version-tests:quarkusDev -Dquarkus.args="-t v1.13.0 v1.12.0 -p 2"

# Test all tags from GHCR
./gradlew :docling-version-tests:quarkusDev -Dquarkus.args="-p 4 --exclude-tags-regex '.*rc.*'"
```

### Docling Serve Version Metadata

The root [`gradle.properties`](../../gradle.properties) holds the one editable Docling Serve image tag (`doclingServeTag`), a list of Python packages to track (`doclingServeTrackedPackages`), and a generated block with the Python versions of that tag and the versions of the tracked packages as locked by that tag's upstream `uv.lock` (for example, the [`v1.41.0` lockfile](https://github.com/docling-project/docling-serve/blob/v1.41.0/uv.lock)). For example:

```properties
doclingServeTag=v1.41.0
doclingServeTrackedPackages=docling-slim,docling-core,tabulate,wcwidth

# BEGIN generated Docling Serve versions
# Do not edit these values by hand. The next run will overwrite them.
doclingServePythonVersion=3.12
pythonVersion=3.12.16
doclingSlimVersion=2.155.0
doclingCoreVersion=2.108.0
tabulateVersion=0.10.0
wcwidthVersion=0.9.5
# END generated Docling Serve versions
```

The tag and the list are edited by hand. `doclingServePythonVersion` and `pythonVersion` are reserved names: they can't be tracked packages and they can't be set outside the block. Everything between the `# BEGIN generated …` and `# END generated …` lines is generated: never edit it by hand. The versions are derived from the tag:

- `doclingServePythonVersion` is the `major.minor` Python of the tag, read from the `.python-version` of the [Docling Serve repository](https://github.com/docling-project/docling-serve/blob/v1.41.0/.python-version).
- `pythonVersion` is the exact CPython patch release that the build-time Python generators run with: the newest stable `<minor>.x` that the pinned uv (the `uv` version in `gradle/libs.versions.toml`) can download for **every** platform it supports (macOS, Linux and Windows, on x86_64 and aarch64). It comes from the `download-metadata.json` that uv ships at its release tag, so a patch that python-build-standalone has published for only some platforms is not picked yet. A minor with no such patch fails the run with a message. Debug and free-threaded builds, prereleases and other implementations don't count.
- Each tracked package version comes from `uv.lock`. Each tracked name is lower-cased, runs of `-`, `_` and `.` are treated as word separators, and the result is converted to lower camel case plus `Version` (`docling-slim` → `doclingSlimVersion`).

The tag also drives the default image of `docling-testcontainers`. A Gradle task generates a package-private constant from `doclingServeTag` at build time, and `DoclingServeContainerConfig.DOCLING_IMAGE_VERSION` and `DOCLING_IMAGE` stay compile-time constants.

#### Maintainer commands

Run Gradle on JDK 21 or later. Both tasks look the versions up upstream on every invocation, are not part of `build`, and never start the compatibility tests or a container:

```bash
# Refresh the Python and tracked package versions for the current doclingServeTag.
./gradlew --no-daemon :docling-version-tests:refreshDoclingServeVersions

# Report drift without writing. Fails if the file differs from the tag's uv.lock.
./gradlew --no-daemon :docling-version-tests:verifyDoclingServeVersions
```

| To | Do |
|---|---|
| Change the pin | Edit `doclingServeTag`, then run the refresh task so the package versions follow the new tag. The weekly run does the same for the newest passing tag. |
| Track another package | Add its name to `doclingServeTrackedPackages`, then run the refresh task. It adds `<name>Version` to the generated block. |
| Stop tracking a package | Remove its name from `doclingServeTrackedPackages`, then run the refresh task. It removes `<name>Version` from the generated block. |
| Reorder the block | Reorder `doclingServeTrackedPackages`, then run the refresh task. The block always follows the list order. |
| Bump uv | Change the `uv` version in `gradle/libs.versions.toml` and add its SHA-256 sums to `uv-checksums.properties`, then run the refresh task. The newest Python patch release can change with uv, and the metadata file has moved between uv releases (a 404 fails the run with the tag and file path, and needs the path in `UvRepositoryClient` updated). |
| Check for drift | Run the verify task. CI runs it on every PR that changes `gradle.properties`, the `uv` version or its checksums. If it fails with differences, run the refresh task and commit `gradle.properties`. |
| Read one version | Use `providers.gradleProperty("<name>Version")` in a build script, as shown below. |

The tasks run the `serve-versions` subcommand of the Quarkus application (`java -jar build/quarkus-app/quarkus-run.jar serve-versions <refresh|verify> --properties-file <path> --uv-version <version>`) so the upstream file fetches go through the same retried CDI beans for every caller. The Gradle tasks pass the `uv` version of `gradle/libs.versions.toml` as `--uv-version`; when you run the jar yourself, pass it explicitly. A missing or malformed `--uv-version` is a usage error (`2`) for `serve-versions`. The weekly run requires it, and `--properties-file`, with `--update-default-image`, and reports a missing one as a usage error (`2`) before it tests any image. Exit codes: `0` success, `10` drift (verify only), `11` validation or lookup failure (including a malformed `.python-version` and a Python minor that uv can't download everywhere), `12` an upstream file stayed unavailable after the retries. The version tester itself uses `11` and `12` for metadata failures with `--update-default-image`. Picocli's own codes stay distinct: `1` for an unexpected error and `2` for a usage error.

Behavior to know about:

- Only the generated block and the `doclingServeTag` line are ever rewritten. Every other byte (comments, unrelated properties, line endings) is preserved.
- Nothing is written unless the input validated, the lookup succeeded, and the updated file reads back with the expected tag and block. A changed file is replaced atomically.
- Repeating a refresh with the same inputs produces no diff. Verify passes exactly when a refresh would not change the file: it reports missing, stale, and untracked entries, and a block that is out of list order or was edited by hand.
- Both marker lines must be present, once each and in order (extra spaces are tolerated). If a marker is missing, every task fails with a message to restore it. Ordinary Gradle builds are unaffected, because to them the markers are just comments.
- `doclingServeTag` must be written on one line as `doclingServeTag=<tag>` (or `:`), so it can be rewritten safely. `doclingServeTag` and `doclingServeTrackedPackages` must be outside the generated block.
- A tracked package whose `<name>Version` is already defined outside the generated block is rejected before any lookup, so an unrelated property is never overwritten.
- A tracked package that is missing from the lockfile fails the run.
- A `.python-version` that isn't a single `major.minor`, and a Python minor with no stable patch downloadable on every supported platform, fail the run.
- A package locked at more than one version fails the run. `uv.lock` selects between versions with environment markers, so the newest version can be the wrong one and none is ever picked.
- Duplicate or colliding package names and duplicate properties are rejected before any lookup or write.
- Gradle resolves `doclingServeTag` and the `<name>Version` properties from `-P` arguments, `ORG_GRADLE_PROJECT_*` environment variables, and `~/.gradle/gradle.properties` before the root `gradle.properties`, while the refresh and verify tasks read only the file. Don't define these properties in your user-level `gradle.properties`. To build against another image once, pass `-PdoclingServeTag=<tag>`.
- Only transient failures (I/O errors, timeouts, HTTP 408, 429 and 5xx) are retried, three times with exponential backoff. A 404 is not retried.
- The build-time Python generators (`docling-python-generator`) fail when `pythonVersion` is not a `doclingServePythonVersion` release, when `pythonVersion` is missing, and when a pinned `<name>Version` is missing. The refresh task builds `docling-core` and so runs those generators too: rerun it with the `-P` override the error message gives (such as `-PdoclingServePythonVersion=3.12` or `-PpythonVersion=3.12.16`), which only lets the build run, and commit the repaired `gradle.properties`. See the troubleshooting table in [buildSrc/README.md](../../buildSrc/README.md#troubleshooting).

#### Reading a version from another module

Other Gradle modules read a value with a lazy provider. Declaring it as a task input lets Gradle reuse the task's output when only the image tag changes and the package version stays the same:

```kotlin
tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generateWcWidthCorpus") {
  scriptName = "wcwidth/generate_wcwidth_corpus.py"
  packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
  outputPath = "export/wcwidth_corpus.tsv"
  outputDirectory = layout.buildDirectory.dir("generated/resources/wcwidthCorpus")
  sourceSet = "test"
}
```

This is the real task in `docling-core/build.gradle.kts`; see "Build-time Python generators" in [AGENTS.md](../../AGENTS.md#build-time-python-generators) for how to add another.
Ordinary builds only read the committed values. They never reach the network.

### CI/CD Integration

GitHub Actions workflow ([`version-tests.yml`](../../.github/workflows/version-tests.yml)) runs this application on a schedule. A simplified version of the step (the real workflow uses a GitHub App token and passes the image, registry and tag filters explicitly):

```yaml
- name: Run version tests
  run: |
    ./gradlew :docling-version-tests:build
    java -jar docling-testing/docling-version-tests/build/quarkus-app/quarkus-run.jar \
      --parallelism 2 \
      --output results \
      --create-github-issue \
      --update-default-image \
      --properties-file "${{ github.workspace }}/gradle.properties" \
      --uv-version "$UV_VERSION" \
      --metadata-output "$GITHUB_OUTPUT"
  env:
    GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }}
```

#### Automatic default image and package version updates

When `--update-default-image` is enabled (the default for scheduled runs; manual runs can disable it with the `updateDefaultImage` input), the tester selects the newest passing stable `vX.Y.Z` tag within the pinned major version of `doclingServeTag` in root `gradle.properties` (or keeps the current pin) and reconciles all tracked package versions from that tag's `uv.lock`.

- Only runs for the official `ghcr.io/docling-project/docling-serve` image.
- Writes machine-readable outputs (`metadata-status`, `current-tag`, `selected-tag`, `update-type`, `updated`, `dry-run`, `newer-failed-tags`) via `--metadata-output "$GITHUB_OUTPUT"`.
- After publishing the compatibility table PR, the workflow opens a separate PR staging only `gradle.properties` when `metadata-status == 'ok'` and `updated == 'true'` — using branch `update-docling-serve-image/<version>` for a tag bump or `refresh-docling-serve-versions/<version>` for a same-tag dependency refresh.
- On a lookup failure, the tester exits non-zero after writing the compatibility report so the compatibility PR can still publish while the version PR is suppressed and the workflow job ends red.
- If the newest passing tag can never be resolved (for example, a tracked package becomes locked at several versions upstream), every weekly run fails and the pin also stays unrefreshed. Stop tracking that package, or run the workflow manually with `updateDefaultImage` set to `false`, until the problem is resolved.
- To preview a weekly update locally without modifying `gradle.properties`, build the application and run it from the repository root. A dry run computes the candidate update, prints it, writes the outputs, and leaves the file untouched:

  ```bash
  ./gradlew --no-daemon -Pjava.version=21 :docling-version-tests:build

  java -jar docling-testing/docling-version-tests/build/quarkus-app/quarkus-run.jar \
    --tags v1.41.0 \
    --output build/version-tests-results \
    --update-default-image \
    --properties-file gradle.properties \
    --uv-version 0.13.13 \
    --dry-run \
    --metadata-output build/version-tests-metadata.txt
  ```

  Test only a few tags with `--tags` to keep the run short. The selection looks at the tags that were tested.

#### Java model parity with docling-core

The `model-parity` subcommand compares the Java model in `docling-core` (`ai.docling.core.DoclingDocument` and every type it reaches) with the JSON Schema of the Python `DoclingDocument` at the pinned `doclingCoreVersion`. The schema comes from `DoclingDocument.model_json_schema()`, run by the build-time Python generator `generateDoclingDocumentSchema` ([`generate_docling_document_schema.py`](src/main/scripts/model/generate_docling_document_schema.py)) with the pinned docling-core. That is the schema docling-core publishes as `docs/DoclingDocument.json`, plus the computed fields (such as `TableData.grid`), which the script adds as `readOnly` properties.

Run either task from the repository root on JDK 21 or later. Neither task publishes to GitHub or starts a Docling Serve container.

```bash
# Fail on drift. Notes alone pass.
./gradlew --no-daemon :docling-version-tests:checkDoclingModelParity

# Write the same report and succeed even with drift.
./gradlew --no-daemon :docling-version-tests:reportDoclingModelParity
```

Both tasks write `model-parity.md` and `model-parity.json` under `docling-testing/docling-version-tests/build/reports/model-parity/`. The reporting task accepts `-PdoclingModelParity.metadataOutput=<file>` to append the paths (`report-path`, `result-path`), counts (`drift-count`, `note-count`) and `has-findings` for CI.

**CI smoke test**

The Java 25 version tester job runs the reporting task against the checked-out revision, then reads the saved JSON with the publisher’s reader. It verifies the pinned version, report bytes, paths, counts and findings flag. It never publishes an issue. To run it locally, supply a fresh file because the CLI appends metadata.

```bash
./gradlew --no-daemon -PdoclingModelParity.metadataOutput="$(mktemp)" :docling-version-tests:modelParitySmokeTest
```

**Reading the report**

- **Drift** flags differences that can lose, reject or add data. The checker matches schema and Java types by name, uses Jackson property names, and checks both serialization and deserialization, including builders. It compares required fields, JSpecify nullability, Jackson null handling, enum literals, subtype mappings and support for reading and writing extra fields.
- **Notes** describe differences in representation. Examples include storing a string enum in a `String`, reading an annotation into a `Map`, merging a subtype into its base, or reading a null collection as empty.
- This is a structural comparison. It cannot verify arbitrary custom serializers, deserializers, or whether every required value survives a round trip. For example, `@JsonInclude(NON_EMPTY)` can omit an empty string that Python requires. Use client tests with both Jackson versions to verify wire behavior.

| CLI exit code | Meaning |
|---|---|
| `0` | No drift, a completed `--report-only` check with any findings, or successful publication |
| `10` | The strict `model-parity` check found drift |
| `11` | The comparison, file handling, result validation or issue operation failed |

**Weekly tracker**

The `model-parity` job runs alongside the version tests. It checks out `main` and uses its pinned versions, so a proposed upgrade cannot close the tracker before it merges. Runs share a concurrency group. The job compares once without a GitHub issue token and shows the checked commit and Markdown report in the job summary. Both drift and notes produce a warning.

Scheduled runs and manual runs with `createGithubIssue` enabled publish the saved JSON using `publishDoclingModelParity` (the `model-parity-publish` subcommand). Only this step needs `GITHUB_TOKEN`. The publisher checks the model identity, JSON structure and counts before contacting GitHub. A missing or invalid result fails publication.

The publisher finds the open issue by its `automation` and `module:docling-core` labels and a marker in its description. It creates an issue for the first finding and updates the description while any drift or notes remain, preserving a maintainer's title. An empty report triggers a comment naming the checked version and closes the issue. Later findings open a new issue.

## Requirements

- **Java 21+** for Gradle and the CLI
- **Docker** or **Podman** (for Testcontainers)
- **Gradle 8.5+**
- **Optional**: GraalVM for native compilation
- **Optional**: `GITHUB_TOKEN` environment variable (for issue creation)

## Output

Results are written to `{output-dir}/results-{timestamp}/`:

```
results/
└── results-2026-03-02T14-30-00.123456Z/
    └── results.md
```

Example `results.md` excerpt:

```markdown
# Results for ghcr.io/docling-project/docling-serve as of 2026-03-02T14:30:00.123456Z

| Tag | Result | Details |
| --- | ------ | ------- |
| v1.13.0 | ✅ SUCCESS | [Click for run details](#v1.13.0-details) |
| v1.12.0 | ❌ FAILURE | [Click for run details](#v1.12.0-details) |
```

## Coverage

View detailed coverage reports for this module on [Codecov](https://codecov.io/gh/docling-project/docling-java/tree/main/docling-testing/docling-version-tests).

## Development

### Adding a New Registry Client

1. Create interface extending `RegistryClient` in `client/`
2. Annotate with `@RegisterRestClient(configKey = "my-registry")`
3. Implement `getTokenForImage` and `getTags` methods
4. Add configuration to `application.yml`:
   ```yaml
   quarkus:
     rest-client:
       my-registry:
         url: https://my-registry.io
   ```
5. Update `RegistryClientFactory` to return your client

### Customizing the Report

Edit the Qute template at `src/main/resources/templates/results/results.md`. Qute syntax:

```markdown
{#each results.results}
  Tag: {it.tag}, Status: {it.result.status.name()}
{/each}
```

## License

This application is part of the `docling-java` project. See [LICENSE](../../LICENSE) for details.

## Contributing

See [CONTRIBUTING.md](../../CONTRIBUTING.md) for contribution guidelines. All commits must follow [Conventional Commits](https://www.conventionalcommits.org/).

## Related Documentation

- [Docling Serve Documentation](https://github.com/docling-project/docling-serve)
- [Quarkus Documentation](https://quarkus.io/guides/)
- [Docling Java API Documentation](../../docs/)
