# Docling Java – Copilot Instructions

[`AGENTS.md`](../AGENTS.md) at the repository root is the source of truth for working in this repository. Read and follow it: it covers the module layout, build and test commands, architecture, code and test conventions, documentation, commits and CI.

If this file and `AGENTS.md` ever disagree, `AGENTS.md` wins.

## Review checklist

The rules from `AGENTS.md` most worth checking in a review:

- **Commits and PR titles** follow [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/). Scopes are optional and limited to `api`, `client`, `testcontainers`, `deps`, `core` and `build` (`.github/semantic.yml`). Every commit carries a DCO sign-off.
- **Jackson** stays `compileOnly` and never becomes a transitive `api` dependency. Shared annotations come from `com.fasterxml.jackson.annotation`; `tools.jackson.*` is only for Jackson 3-specific wiring.
- **Nullability** uses JSpecify: non-null by default, `org.jspecify.annotations.Nullable` where `null` is allowed.
- **Javadoc** is present and accurate on every public type and method.
- **New packages** in a library module are exported in its `module-info.java`.
- **Dependency versions** live only in `gradle/libs.versions.toml`; new published modules are added to `docling-bom`.
- **Tests** use JUnit Jupiter and AssertJ only, and test classes are named `*Tests`.
- **Model changes** to request or response types in `docling-core` or `docling-serve-api` come with tests in `AbstractDoclingServeClientTests`, so they run with both Jackson 2 and Jackson 3.
- **New enum constants** are added at the end of the enum, so existing ordinals don't change.
- **Formatting** matches Spotless: comparisons and `instanceof` operands of `&&`, `||` and ternary conditions are parenthesized, and braced statements are separated from their neighbors by a blank line.
- **Docling Serve version metadata**: the generated `<name>Version` lines between the markers in `gradle.properties` are not hand-edited (only `doclingServeTag` and `doclingServeTrackedPackages` are), and `DOCLING_IMAGE_VERSION` is not a literal.
- **Build-time Python generators** use `RunPythonGenerator` with a package pinned through `<name>Version` in `gradle.properties` (never hand-set `pythonVersion`), and nothing generated is checked in. Generated Java carries the fully qualified `@javax.annotation.processing.Generated` and the module has `requires static java.compiler;`.
- **Documentation**: user-visible changes update the relevant page in `docs/src/doc/docs/` and add an entry to `docs/src/doc/docs/whats-new.md`.
