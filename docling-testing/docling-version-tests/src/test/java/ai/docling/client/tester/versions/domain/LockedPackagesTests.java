package ai.docling.client.tester.versions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;

import org.junit.jupiter.api.Test;

import ai.docling.client.tester.versions.VersionFixtures;

class LockedPackagesTests {
  private static final String TAG = VersionFixtures.TAG;

  @Test
  void resolvesTheBaselineFromTheExcerptInTrackedOrder() {
    assertThat(VersionFixtures.resolve(VersionFixtures.lockfile(), VersionFixtures.BASELINE_PACKAGES).packages())
        .extracting(ResolvedPackage::propertyName, ResolvedPackage::version)
        .containsExactly(
            tuple("doclingSlimVersion", "2.155.0"), tuple("doclingCoreVersion", "2.108.0"), tuple("tabulateVersion", "0.10.0"), tuple("wcwidthVersion", "0.9.5")
        );
  }

  @Test
  void matchesLockedNamesWithDifferentCaseAndSeparators() {
    var lockfile = """
        [[package]]
        name = "Ruamel.Yaml"
        version = "0.18.0"

        [[package]]
        name = "typing__extensions"
        version = "4.15.0"
        """;

    assertThat(VersionFixtures.resolve(lockfile, List.of("ruamel-yaml", "typing.extensions")).packages())
        .extracting(ResolvedPackage::version)
        .containsExactly("0.18.0", "4.15.0");
  }

  @Test
  void skipsLockedPackagesWithoutAVersion() {
    var lockfile = """
        [[package]]
        name = "docling-serve"
        source = { virtual = "." }

        [[package]]
        name = "wcwidth"
        version = "0.9.5"
        """;

    assertThat(VersionFixtures.resolve(lockfile, List.of("wcwidth")).packages())
        .extracting(ResolvedPackage::version)
        .containsExactly("0.9.5");
  }

  @Test
  void acceptsTheSameVersionLockedMoreThanOnce() {
    var lockfile = """
        [[package]]
        name = "wcwidth"
        version = "0.9.5"

        [[package]]
        name = "wcwidth"
        version = "0.9.5"
        """;

    assertThat(VersionFixtures.resolve(lockfile, List.of("wcwidth")).packages())
        .extracting(ResolvedPackage::version)
        .containsExactly("0.9.5");
  }

  @Test
  void failsForAPackageThatIsNotLocked() {
    assertThatThrownBy(() -> VersionFixtures.resolve(VersionFixtures.lockfile(), List.of("wcwidth", "no-such-package")))
        .isInstanceOf(LockedPackageNotFoundException.class)
        .hasMessage("Package 'no-such-package' is not locked in uv.lock for tag v1.41.0");
  }

  @Test
  void failsWithoutPickingAVersionWhenSeveralAreLocked() {
    assertThatThrownBy(() -> VersionFixtures.resolve(VersionFixtures.lockfile(), List.of("accelerate")))
        .isInstanceOf(AmbiguousLockedVersionException.class)
        .hasMessageContaining("'accelerate'")
        .hasMessageContaining(TAG)
        .hasMessageContaining("1.15.0, 1.16.0")
        .hasMessageContaining("environment markers");
  }

  @Test
  void failsForMalformedToml() {
    assertThatThrownBy(() -> LockedPackages.parse(TAG, "this is = = not toml\n[[package"))
        .isInstanceOf(MalformedLockfileException.class)
        .hasMessageContaining("Malformed uv.lock for tag v1.41.0");
  }

  @Test
  void failsWhenThereAreNoPackageTables() {
    assertThatThrownBy(() -> LockedPackages.parse(TAG, "version = 1\n"))
        .isInstanceOf(MalformedLockfileException.class)
        .hasMessageContaining("no [[package]] table");
  }

  @Test
  void failsWhenPackageIsNotAnArrayOfTables() {
    assertThatThrownBy(() -> LockedPackages.parse(TAG, "package = 1\n"))
        .isInstanceOf(MalformedLockfileException.class)
        .hasMessageContaining("package is not an array of tables");
  }

  @Test
  void failsWhenAPackageHasNoNameOrANonStringName() {
    assertThatThrownBy(() -> LockedPackages.parse(TAG, "[[package]]\nversion = \"1.0.0\"\n"))
        .isInstanceOf(MalformedLockfileException.class)
        .hasMessageContaining("has no name");

    assertThatThrownBy(() -> LockedPackages.parse(TAG, "[[package]]\nname = 5\nversion = \"1.0.0\"\n"))
        .isInstanceOf(MalformedLockfileException.class)
        .hasMessageContaining("not a string");
  }
}
