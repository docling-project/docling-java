# Contributing guide

**Want to contribute? Great!** 
We try to make it easy, and all contributions, even the smaller ones, are more than welcome.
This includes bug reports, fixes, documentation, examples... 
But first, read this page (including the small print at the end).

* [Legal](#legal)
* [Reporting an issue](#reporting-an-issue)
* [Before you contribute](#before-you-contribute)
  + [Discuss non-trivial contribution ideas with committers](#discuss-non-trivial-contribution-ideas-with-committers)
  + [Create your branch from main](#create-your-branch-from-main)
  + [Keep commits focused](#keep-commits-focused)
  + [Code reviews](#code-reviews)
  + [PR Guidelines](#pr-guidelines)
  + [Coding Guidelines](#coding-guidelines)
  + [Continuous Integration](#continuous-integration)
  + [Tests and documentation are not optional](#tests-and-documentation-are-not-optional)
* [Setup](#setup)
  + [IDE Config and Code Style](#ide-config-and-code-style)
* [Build](#build)
* [The small print](#the-small-print)

## Legal

All original contributions are licensed under the[MIT License](https://opensource.org/license/mit), or, if another license is specified as governing the file or directory being modified, such other license.

All contributions are subject to the [Developer Certificate of Origin (DCO)](https://developercertificate.org/).
The DCO text is also included verbatim in the [dco.txt](dco.txt) file in the root directory of the repository.

## Reporting an issue

This project uses GitHub issues to manage the issues. Open an issue directly in GitHub.

If you believe you found a bug, please indicate a way to reproduce it, what you are seeing and what you would expect to see.
Don't forget to indicate your Java version. We use Java 17 as the baseline for this project, and we test against the current LTS versions (17, 21, 25) as well as the latest Java release (27).

Run Gradle with JDK 21 or later to include the `docling-version-tests` module. The same JDK is needed for the tasks that refresh or verify the Docling Serve version metadata in the root `gradle.properties` (see the [module README](docling-testing/docling-version-tests/README.md#docling-serve-version-metadata)).

The default image constant of `docling-testcontainers` is generated from `doclingServeTag` at build time. After a fresh clone or a clean, run `./gradlew --no-daemon :docling-testcontainers:compileJava` once so your IDE can resolve `DoclingServeImageVersion`.

`docling-core` generates its Unicode width tables (`WcWidthTables`) and the `wcwidth` test corpus at build time with Python, so the first build needs network access to download a pinned `uv` and a managed CPython (about 100 MB on disk, cached in `~/.gradle/caches/docling-uv`). You don't need Python installed. After a fresh clone or a clean, run `./gradlew --no-daemon :docling-core:compileJava` once so your IDE can resolve `WcWidthTables`. Running the tests (`:docling-core:test`) also generates the Markdown/text export golden files, which downloads the docling-core source archive (about 82 MiB, cached by Gradle) and installs docling-core and its dependencies with uv (the uv cache grows to about 300 MB). Building on macOS, Windows or glibc-based Linux (x86_64 or aarch64) is supported.

This also applies to anyone who rebuilds `docling-core` from source, such as a distribution that builds without network access: seed the caches first. Compiling offline needs the `uv` archive and a uv cache with the managed CPython and `wcwidth`; running the tests offline needs more: both Gradle's cached docling-core source archive and uv's cached interpreter and packages. Run `./gradlew --no-daemon :docling-core:test` once with network access and keep the Gradle user home's `caches/` directory (it holds the `uv` archive, the docling-core source archive and `caches/docling-uv`), or point `-Pdocling.python.cacheDir=<dir>` at a prepared uv cache (the source archive is still needed in Gradle's cache), then build with `--offline`, which also keeps `uv` offline. Behind a mirror, set `UV_INDEX_URL` (or `UV_DEFAULT_INDEX`) and `UV_PYTHON_INSTALL_MIRROR`; the build passes them on to `uv`.

### Adding a build-time Python generator

Use the wcwidth generators in `docling-core/build.gradle.kts` as the example:

1. Put the script in `src/<source set>/scripts/<use case>/`. It accepts `--output <path>` and writes data only.
2. Pin the package through `doclingServeTrackedPackages` in the root `gradle.properties`, run `./gradlew --no-daemon :docling-version-tests:refreshDoclingServeVersions` (JDK 21+), and read it with `providers.gradleProperty("<name>Version")`. Never edit the generated block by hand.
3. Register a `RunPythonGenerator` task (`scriptName`, `packages`, `outputPath`, `outputDirectory`, and `sourceSet = "test"` for test-only output) in a module that applies `docling-python-generator`. A task that reads its result uses the generator's `outputFile`.
4. To produce Java, render it from the JSON with a small Kotlin task in `buildSrc` that carries `@javax.annotation.processing.Generated` (fully qualified, no imports) and has unit tests, and add `requires static java.compiler;` to the module's `module-info.java`.

[buildSrc/README.md](buildSrc/README.md#build-time-python-generators) is the full guide: the script contract, every task property with its meaning, renderers, an example with several pinned packages, input data and a directory of output files, and troubleshooting.

## Before you contribute

To contribute, use GitHub Pull Requests, from your **own** fork.

Also, make sure you have set up your Git authorship correctly:

```
git config --global user.name "Your Full Name"
git config --global user.email your.email@example.com
```

If you use different computers to contribute, please make sure the name is the same on all your computers.

If you work with an AI coding agent, point it at [AGENTS.md](AGENTS.md), which describes the project layout, build commands and conventions for agents. The same rules apply to agent-written commits and pull requests.

We may use this information to acknowledge your contributions in release announcements.

### Discuss non-trivial contribution ideas with committers
If you're considering anything more than correcting a typo or fixing a minor bug, please discuss it by [creating an issue on our issue tracker](https://github.com/docling-project/docling-java/issues?q=is%3Aissue) before submitting a pull request. We're happy to provide guidance but please spend an hour or two researching the subject on your own, including searching the forums for prior discussions.

### Create your branch from `main`
Create your feature branch to be submitted as a pull request from `main`.

### Keep commits focused
Remember each issue should be focused on a single item of interest since the issues are used to produce the changelog. Since each commit should be tied to a single GitHub issue, ensure that your commits are focused. For example, do not include an update to a transitive library in your commit unless the GitHub issue is to update the library. Reviewing your commits is essential before sending a pull request.

### Code reviews

All submissions, including submissions by project members, need to be reviewed by at least one committer before being merged.

[GitHub Pull Request Review Process](https://docs.github.com/en/pull-requests/collaborating-with-pull-requests/reviewing-changes-in-pull-requests/about-pull-request-reviews) is followed for every pull request.

### PR Guidelines
We follow the [Conventional Commits specification](https://www.conventionalcommits.org/en/v1.0.0/). Please follow the spec when creating commits and pull requests!

### Coding Guidelines

- Commits should be atomic and semantic. 
    - Please properly squash your pull requests before submitting them.
    - Fixup commits can be used temporarily during the review process, but things should be squashed at the end to have meaningful commits.

We use merge commits, so the GitHub Merge button cannot do that for us. If you don't know how to do that, just ask in your pull request. We will be happy to help!

### Continuous Integration

Because we are all humans, all changes must go through continuous integration. CI is based on GitHub Actions, which means that everyone has the ability to automatically execute CI in their forks as part of the process of making changes. We ask that all non-trivial changes go through this process, so that the contributor gets immediate feedback, while at the same time keeping our CI fast and healthy for everyone.

The process requires only one additional step to enable Actions on your fork (clicking the green button in the actions tab). [See the full video walkthrough](https://youtu.be/egqbx-Q-Cbg) for more details on how to do this.

You should occasionally sync the `main` branch of your fork with `main` of this repo.

### Tests and documentation are not optional

Don't forget to include tests in your pull requests. If any tests fail (regardless if they are tests you wrote/modified or not) then it is your responsibility to figure out what went wrong before submitting. We don't keep code that doesn't pass tests in the codebase. All tests should be passing when you first clone the repository. If a test you didn't touch now doesn't pass, then something you did in the changes you made has broken an existing test.

Also don't forget the documentation ([reference documentation](docs), javadoc, etc).

## Setup

If you have not done so on this machine, you need to:
 
* Install Git and configure your GitHub access
* Install Java SDK 17+ (OpenJDK/Temurin recommended)

### IDE Config and Code Style

The project has a `.editorconfig` file checked into the root. Please make sure the rules in there are adhered to by your IDE.

## Build

To run a full build locally:

```bash
./gradlew --no-daemon build
```

To run code linting locally:

```bash
./gradlew --no-daemon spotlessCheck
```

To automatically apply formatting fixes:

```bash
./gradlew --no-daemon spotlessApply
```

`spotlessCheck` enforces Java formatting plus basic whitespace rules (LF line endings, no trailing whitespace, and final newline). Statements with a braced body (`if`, `for`, `while`, `do`, `try`, `switch`, `synchronized` and nested blocks) are separated from the statements around them by a blank line, except at the start or end of their enclosing block.

Spotless wraps comparisons and `instanceof` checks used as operands of `&&` or `||`, or as ternary conditions. A ternary also wraps its whole condition when it combines predicates with `&&` or `||`, as in `((item != null) && enabled) ? item : fallback`. A simple condition stays as written, as in `enabled ? item : fallback`.

Spotless preserves formatting inside Javadoc comments, including HTML list indentation, and trims trailing whitespace.

IDE style settings are still driven by `.editorconfig`.

## The small print

This project is an open source project, please act responsibly, be nice, polite and enjoy!
