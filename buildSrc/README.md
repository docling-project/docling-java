# buildSrc

The convention plugins, custom tasks and Spotless steps of the build. [AGENTS.md](../AGENTS.md#convention-plugins-buildsrcsrcmainkotlin) lists the plugins. This file is the guide to the build-time Python generators, which run Python at build time to generate code or test data from a pinned Python package.

Run the tests of the build logic with `./gradlew --no-daemon :buildSrc:test` (`build` doesn't run them).

## Build-time Python generators

### What they are for

Some behavior of this library is ported from Python packages that Docling Serve ships, such as `wcwidth`. A generator runs a small Python script with those packages, pinned to the versions Docling Serve locks, and writes data that the build uses: a Java class, test resources or golden files. Nothing generated is checked in. When the weekly Docling Serve PR bumps a pinned version, the next build regenerates everything and reruns the tests.

[`docling-core`](../docling-core/build.gradle.kts) has two generators, the worked examples of this guide:

| Task | Script | Output |
|---|---|---|
| `generateWcWidthTablesData` | [`src/main/scripts/wcwidth/generate_wcwidth_tables.py`](../docling-core/src/main/scripts/wcwidth/generate_wcwidth_tables.py) | JSON, rendered into the `WcWidthTables` Java class by `generateWcWidthTables` |
| `generateWcWidthCorpus` | [`src/test/scripts/wcwidth/generate_wcwidth_corpus.py`](../docling-core/src/test/scripts/wcwidth/generate_wcwidth_corpus.py) | The `export/wcwidth_corpus.tsv` test resource |

### How a generator runs

1. The `docling-python-generator` plugin ([`PythonGeneratorPlugin`](src/main/kotlin/ai/docling/gradle/python/PythonGeneratorPlugin.kt)) downloads the `uv` release named by `uv` in `gradle/libs.versions.toml` from GitHub, verifies its SHA-256 against [`src/main/resources/ai/docling/gradle/python/uv-checksums.properties`](src/main/resources/ai/docling/gradle/python/uv-checksums.properties), and unpacks it once per machine (the [`ExtractUv`](src/main/kotlin/ai/docling/gradle/python/ExtractUv.kt) artifact transform).
2. [`RunPythonGenerator`](src/main/kotlin/ai/docling/gradle/python/RunPythonGenerator.kt) runs `uv run --no-project --no-config --python <pythonVersion> --with <name>==<version> ... bootstrap.py <pins> <script> <arguments> --output <file>`. uv downloads a managed CPython and the pinned wheels into its cache, `~/.gradle/caches/docling-uv/<uv version>/`.
3. [`bootstrap.py`](src/main/resources/ai/docling/gradle/python/bootstrap.py) checks that every pinned package is installed at its pinned version (compared after PEP 440 normalization) and fails the task otherwise. It then runs the script.
4. The script writes its result to the path after `--output`. Gradle caches the output like any other task output: the task reruns only when the script, its input files, the pins, the arguments, the output path or `pythonVersion` change.

No host Python is used. The task drops `GITHUB_TOKEN`, `GH_TOKEN`, `PYTHON*`, an activated virtual or Conda environment (`VIRTUAL_ENV`, `CONDA_PREFIX`) and the `UV_*` variables that could change the interpreter or packages; it keeps the network settings (`UV_INDEX_URL`, `UV_DEFAULT_INDEX`, `UV_EXTRA_INDEX_URL`, `UV_INSECURE_HOST`, `UV_NATIVE_TLS`, `UV_SYSTEM_CERTS`, `UV_HTTP_TIMEOUT`, `UV_CONCURRENT_DOWNLOADS`, `UV_OFFLINE`, `UV_PYTHON_INSTALL_MIRROR`). It sets `PYTHONHASHSEED=0`, `PYTHONUTF8=1` and `PYTHONNOUSERSITE=1` (so the user site directory and its `usercustomize.py` stay out, even for a generator without pinned packages), and `UV_OFFLINE=1` when Gradle runs with `--offline`.

### Adding a generator, step by step

#### 1. Pin the Python packages

Every package the script imports at a specific version must be pinned to the version that Docling Serve locks:

1. Add its name to `doclingServeTrackedPackages` in the root [`gradle.properties`](../gradle.properties) (the list is comma-separated).
2. Run `./gradlew --no-daemon :docling-version-tests:refreshDoclingServeVersions` (Gradle on JDK 21+). It adds `<name>Version` to the generated block, read from the `uv.lock` of `doclingServeTag`, for example `doclingCoreVersion` for `docling-core`.
3. Commit [`gradle.properties`](../gradle.properties). Never edit the generated block by hand, and never hard-code a version in a build script.

The property name is the normalized package name in lower camel case followed by `Version` (`docling-core` becomes `doclingCoreVersion`, `Docling_Core` too). Read it with `providers.gradleProperty("<name>Version")`.

#### 2. Write the script

Put it under `src/<source set>/scripts/<use case>/` of the module: `src/main/scripts/...` if its output feeds production code, `src/test/scripts/...` if it only feeds tests. Each source set has a `pythonScripts` directory set for this directory.

The script contract:

- **Arguments:** it receives the task's `arguments` first, then `--output <absolute path>`. Parse them with `argparse`.
- **Output:** it writes to the `--output` path, as a file, or as a directory it creates (`os.makedirs(args.output)`) when it produces many files. The parent directories already exist. It must not write anywhere else.
- **Data only:** it emits data (JSON, TSV, text). When the build needs Java, a Kotlin renderer task turns the data into Java (step 4), so the Java stays reviewable and unit tested.
- **Deterministic:** the same inputs must produce byte-identical output: sort what you iterate over, seed any randomness (`random.seed(...)`), write with `encoding="utf-8", newline="\n"`, and record no timestamps or absolute paths.
- **No version checks:** [`bootstrap.py`](src/main/resources/ai/docling/gradle/python/bootstrap.py) already fails the task when a package isn't at its pin. Recording the version in the output (`importlib.metadata.version("wcwidth")`) is useful, though, for a header or a test assertion.
- **Entry point:** put the code in `main()` and call it under `if __name__ == "__main__":`.
- **Working directory:** the script runs in the task's temporary directory, not in the project. Its own directory is on `sys.path`, so it can import helper modules next to it.

#### 3. Register the task

Apply the plugin in the module's `build.gradle.kts` and register one `RunPythonGenerator` per script:

```kotlin
plugins {
  id("docling-python-generator")
}

tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generateWcWidthCorpus") {
  description = "Runs generate_wcwidth_corpus.py with the pinned wcwidth to write the differential test corpus."
  scriptName = "wcwidth/generate_wcwidth_corpus.py"
  packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
  outputPath = "export/wcwidth_corpus.tsv"
  outputDirectory = layout.buildDirectory.dir("generated/resources/wcwidthCorpus")
  sourceSet = "test"
}
```

With `sourceSet = "test"` (and the default `outputKind`, resources), `outputDirectory` becomes a test resources root: `processTestResources` depends on the task, and the test reads the file from the classpath (`/export/wcwidth_corpus.tsv`). No `sourceSets` block is needed.

##### Properties you set

| Property | Type | Required | Meaning |
|---|---|---|---|
| `scriptName` | `String` | Yes, or `script` | The script's path inside `src/<source set>/scripts`, such as `wcwidth/generate.py`. It is a path, not a pattern. The source set is `sourceSet`, or `main` when that is unset. A missing script fails with the directories that were searched. |
| `script` | `RegularFile` | No | The script as a file anywhere. Overrides `scriptName`; mostly useful in tests. |
| `packages` | `Map<String, String>` | Usually | Pinned packages, `name -> version`. Use `packages.put("<name>", providers.gradleProperty("<name>Version"))`. Each is installed with `--with name==version` and verified before the script runs. Names and versions are validated, so they can't inject uv options. |
| `outputPath` | `String` | Yes | The file (or directory) the script writes, relative to `outputDirectory`, such as `export/data.tsv` or `golden`. It must stay inside `outputDirectory`. |
| `outputDirectory` | `Directory` | Yes | Where the output goes, under `build/generated/...`. Give every task a directory of its own. Gradle deletes the files of the previous run before each run. |
| `sourceSet` | `String` | No | The source set that consumes `outputDirectory`, usually `test`. It also selects the `scripts` directory for `scriptName`. Leave it unset when the output only feeds another task, such as a renderer. |
| `outputKind` | `OutputKind` | No | `RESOURCES` (the default) or `JAVA`: how `sourceSet` uses `outputDirectory`. Python emits data, so this stays `RESOURCES`; Java comes from a renderer. |
| `arguments` | `List<String>` | No | Arguments for the script, passed before `--output`. They are a cache key, so an absolute path in them makes the key machine-specific: prefer passing a relative path, or a value the script resolves itself. |
| `inputFiles` | `FileCollection` | No | Files or directories the script reads, such as data you pass through `arguments`. Declaring them makes the task rerun when they change. They are tracked by relative path, with line endings normalized. |
| `pythonVersion` | `String` | No | The exact CPython, such as `3.12.16`. Defaults to the generated `pythonVersion` Gradle property; leave it alone. |
| `expectedPythonMinor` | `String` | No | Defaults to `doclingServePythonVersion`; the task fails when `pythonVersion` isn't a release of it. |

The plugin sets the rest (`uvDirectory`, `uvTargetTriple`, `uvVersion`, `uvHome`, `hostPlatform`, `offline`); don't set them in a build script. `group` defaults to `build`; set a `description`.

##### Reading the output from another task

`outputFile` is the `Provider<RegularFile>` of `outputPath` inside `outputDirectory`. It carries the task dependency, so a consumer needs no `dependsOn`:

```kotlin
tablesJson = generateWcWidthTablesData.flatMap { it.outputFile }
```

For a directory output, use `outputDirectory.dir(outputPath)` the same way (`generate.flatMap { it.outputDirectory.dir(it.outputPath) }`).

#### 4. Render Java, if the output is code

Write a renderer task in [`buildSrc/src/main/kotlin/ai/docling/gradle/<use case>/`](src/main/kotlin/ai/docling/gradle/), modeled on [`GenerateWcWidthTables`](src/main/kotlin/ai/docling/gradle/wcwidth/GenerateWcWidthTables.kt):

- `@CacheableTask`, extends `DefaultTask` and implements [`GeneratedSourceRoot`](src/main/kotlin/ai/docling/gradle/generate/GeneratedSourceRoot.kt). In `init`, set `sourceSet.convention("main")`, `outputKind.convention(OutputKind.JAVA)` and `generatedBy.convention(path)`.
- Inputs: the JSON as an `@InputFile` with `@PathSensitive(PathSensitivity.NONE)`, and `generatedBy` as an `@Input`. Output: `@get:OutputDirectory abstract override val outputDirectory: DirectoryProperty`.
- Put the rendering in a pure function (`render(json, generatedBy): String`) that validates everything it reads (types, ranges, characters that could break a Java string) and fails with an `IllegalArgumentException` naming the field.
- The generated class carries the fully qualified `@javax.annotation.processing.Generated(value = "<task path>", comments = "<input, e.g. wcwidth 0.9.5>")`, a `// Generated ... Do not edit.` comment, and no imports. Use LF line endings and a final newline. The module needs `requires static java.compiler;` in `module-info.java`.
- An internal class that nothing reflects on goes in `nativeImageMetadata { excludeClasses("<binary name>") }` of the module.
- Unit test it in [`buildSrc/src/test/kotlin`](src/test/kotlin) with `ProjectBuilder`, as [`GenerateWcWidthTablesTests`](src/test/kotlin/ai/docling/gradle/wcwidth/GenerateWcWidthTablesTests.kt) does: the exact rendered source, determinism and every validation failure.

Register it in the module's build script, fed by the generator:

```kotlin
val generateWcWidthTablesData = tasks.register<ai.docling.gradle.python.RunPythonGenerator>("generateWcWidthTablesData") {
  scriptName = "wcwidth/generate_wcwidth_tables.py"
  packages.put("wcwidth", providers.gradleProperty("wcwidthVersion"))
  outputPath = "wcwidth_tables.json"
  outputDirectory = layout.buildDirectory.dir("generated/data/wcwidthTables")
}

tasks.register<ai.docling.gradle.wcwidth.GenerateWcWidthTables>("generateWcWidthTables") {
  tablesJson = generateWcWidthTablesData.flatMap { it.outputFile }
  outputDirectory = layout.buildDirectory.dir("generated/sources/wcwidthTables/java/main")
}
```

#### 5. Make the tests version-aware, if they need to be

When a test asserts something about the pinned version, pass it in as a system property instead of writing the version down a second time:

```kotlin
tasks.withType<Test>().configureEach {
  val doclingCoreVersion = providers.gradleProperty("doclingCoreVersion")
  inputs.property("doclingCoreVersion", doclingCoreVersion)
  jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Ddocling.core.version=${doclingCoreVersion.get()}") })
}
```

#### 6. Check it

- `./gradlew --no-daemon :<module>:build` runs the generator, and a second run shows it `UP-TO-DATE`.
- `./gradlew --no-daemon :<module>:<task> --rerun` reruns it; with a deterministic script the output is byte-identical, so downstream tasks stay `UP-TO-DATE`.
- `-P<name>Version=<other version>` reruns the generator with another pin, which is how a weekly bump behaves.
- Update the docs listed under "Documentation" in [`AGENTS.md`](../AGENTS.md#documentation), including this guide when you learn something new.

### Example: golden files with input data (#851)

`docling-core` generates the Markdown/text export golden files this way (see [`docling-core/build.gradle.kts`](../docling-core/build.gradle.kts) and [`generate_golden_files.py`](../docling-core/src/test/scripts/export/generate_golden_files.py)):

- `generateGoldenFiles` pins `docling-core`, `tabulate` and `wcwidth` (`doclingCoreVersion`, `tabulateVersion`, `wcwidthVersion`), writes the directory `export/golden` and is a test resources root (`sourceSet = "test"`).
- Both Jackson test suites compare the full Markdown export with the generated file. For Python versions before 2.109.0, which omitted code languages from fences, the tests also accept an exact match after clearing only `code_language` on a copy of the document. The generated files and plain-text comparisons stay unchanged.
- [`registerDoclingCoreExportFixtures`](src/main/kotlin/ai/docling/gradle/export/DoclingCoreExportFixtures.kt) registers the `extractDoclingCoreTestData` task. It resolves the GitHub source archive at the pinned tag through a scoped Ivy repository and a detached configuration, which keeps the archive out of the module's SBOM. A built-in `Sync` task over `tarTree` extracts the 13 documents listed in [`golden_sources.tsv`](../docling-core/src/test/resources/export/golden/golden_sources.tsv). The manifest maps each golden case name to its upstream filename. Gradle uses it to select archive entries, Python reads it through `--manifest`, and the export tests read it from the test classpath. The generator tracks both the manifest and the extracted documents as inputs, so renaming a case reruns generation.
- `wcwidth` is pinned too, although docling-core doesn't depend on it: `tabulate` pads wide characters with `wcwidth` when it is installed, as it is in the Docling Serve image. `--with` pins only the listed packages; the other dependencies of docling-core resolve to the newest compatible versions, so if one of them changes the output, pin it too (track it in `doclingServeTrackedPackages`).
- The Javadoc of `DoclingDocument.toMarkdown()` and `toText()` names the version through a custom `@pythonExport` tag that `docling-core/build.gradle.kts` configures with `doclingCoreVersion` as an input of the `javadoc` task. The docs read the same property as `{{ gradle.docling_core_version }}`.
- `--sources` and `--manifest` are passed relative to the generator's working directory (`temporaryDir`) with invariant separators, so identical checkouts share one build cache key.

### Gradle properties

| Property | Where | Meaning |
|---|---|---|
| `uv` | [`gradle/libs.versions.toml`](../gradle/libs.versions.toml) | The uv release. When you bump it, add its six SHA-256 sums (from the `.sha256` files of the GitHub release) to [`uv-checksums.properties`](src/main/resources/ai/docling/gradle/python/uv-checksums.properties), then run the refresh task: the newest downloadable Python patch can change. |
| `pythonVersion`, `doclingServePythonVersion` | generated block of [`gradle.properties`](../gradle.properties) | The exact CPython and the Python minor of Docling Serve. Generated; never hand-set. |
| `<name>Version` | generated block of [`gradle.properties`](../gradle.properties) | The pinned package versions. Generated from `doclingServeTrackedPackages`. |
| `docling.python.cacheDir` | command line or [`gradle.properties`](../gradle.properties) | Moves the uv cache (managed Pythons and wheels) from `~/.gradle/caches/docling-uv`. |
| `uvVersion` | command line | Overrides the uv version of the catalog, for experiments. |

`./gradlew --no-daemon cleanPythonCache` deletes the uv cache.

### Platforms and offline builds

Generators run on macOS, Windows and glibc-based Linux, on x86_64 and aarch64. musl is detected from the C library the Gradle JVM loaded ([`MuslLibc`](src/main/kotlin/ai/docling/gradle/python/MuslLibc.kt)), not from the files on disk, so a glibc host with musl installed still works. On other platforms (musl Linux, ppc64le, s390x, riscv64, FreeBSD), only the generator tasks fail, naming the platform. Adding a platform means a row in [`uv-checksums.properties`](src/main/resources/ai/docling/gradle/python/uv-checksums.properties), a case in [`UvRelease.assetFor`](src/main/kotlin/ai/docling/gradle/python/UvRelease.kt), and an entry in [`PythonDownloads.REQUIRED_PLATFORMS`](../docling-testing/docling-version-tests/src/main/java/ai/docling/client/tester/versions/domain/PythonDownloads.java) of [`docling-version-tests`](../docling-testing/docling-version-tests).

Compiling `docling-core` on a cold cache runs the `wcwidth` generators, which put about 100 MB in the uv cache (uv, a CPython, `wcwidth`). Running the export tests also runs `generateGoldenFiles`: it downloads the docling-core source archive (about 82 MiB, into Gradle's cache; only the 13 documents of `golden_sources.tsv`, about 9.6 MB, are extracted) and installs docling-core, tabulate and wcwidth with their dependencies, so the uv cache grows to about 300 MB.

For a build without network access, run `:docling-core:test` once with network access, keep the Gradle user home's `caches/` (or point `docling.python.cacheDir` at a prepared uv cache) and build with `--offline`. Compiling offline needs only the `uv` archive and the uv cache seeded by the `wcwidth` generators; running the tests offline needs both Gradle's cached docling-core source archive and uv's cached interpreter and packages.

### Troubleshooting

The refresh task builds `docling-core` too, so it runs the generators. When [`gradle.properties`](../gradle.properties) is broken, the `-P` override in the commands below only lets that build run; the refresh then writes the right values from the pinned Docling Serve tag.

| Failure | Cause and fix |
|---|---|
| `Generator script '<name>' not found in the scripts of source set '<set>'` | `scriptName` is relative to `src/<set>/scripts`, and `<set>` is `sourceSet` (default `main`). Move the script or set `sourceSet`. |
| uv fails with `No solution found when resolving --with dependencies` | The pinned version doesn't exist for this Python, or the package name is wrong. Check the name, `<name>Version` and `pythonVersion`. |
| `Pinned package version mismatch` | An installed package isn't at its pin, for example because one pinned package requires another version of a second one. The message lists each package with the expected and found versions. |
| `'pythonVersion' (x) is not a y release` | The two generated Python versions disagree, usually after a hand edit or a bad merge of [`gradle.properties`](../gradle.properties). Run the command the message gives, `./gradlew --no-daemon :docling-version-tests:refreshDoclingServeVersions -PdoclingServePythonVersion=<minor of pythonVersion>`, and commit [`gradle.properties`](../gradle.properties). |
| `Gradle property 'pythonVersion' is missing` | Run `./gradlew --no-daemon :docling-version-tests:refreshDoclingServeVersions -PpythonVersion=3.12.16` (any patch release of `doclingServePythonVersion`) and commit [`gradle.properties`](../gradle.properties). |
| `property 'packages' doesn't have a configured value` | A `<name>Version` that a generator pins is missing from [`gradle.properties`](../gradle.properties). Run `./gradlew --no-daemon :docling-version-tests:refreshDoclingServeVersions -P<name>Version=<any version>` and commit [`gradle.properties`](../gradle.properties); the build script of the module shows which properties it reads. |
| `No SHA-256 recorded for uv <version>` | The uv version was bumped without its checksums. Add the six rows to [`uv-checksums.properties`](src/main/resources/ai/docling/gradle/python/uv-checksums.properties). |
| `The build-time Python generators can't run on <platform>` | See "Platforms and offline builds". |
| `Python generator '<script>' failed with exit code N` | The script failed; its error output follows. Run with `--info` to see its standard output too. |
| The generated class can't be resolved in the IDE | Run `./gradlew --no-daemon :<module>:compileJava` once after a clone or a clean. |

### Testing the infrastructure

[`buildSrc/src/test/kotlin/ai/docling/gradle/python/PythonGeneratorPluginTests.kt`](src/test/kotlin/ai/docling/gradle/python/PythonGeneratorPluginTests.kt) runs real fixture builds through TestKit (it needs network access once and caches uv in `buildSrc/build/python-generator-tests`). Add a case there when you change `RunPythonGenerator` or the plugin. Renderers are tested without Python, with `ProjectBuilder`.
