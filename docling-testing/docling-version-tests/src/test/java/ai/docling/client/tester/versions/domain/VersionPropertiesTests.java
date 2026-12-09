package ai.docling.client.tester.versions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import ai.docling.client.tester.versions.VersionFixtures;

class VersionPropertiesTests {
  private static final List<ResolvedPackage> BASELINE = VersionFixtures.resolve(VersionFixtures.lockfile(), VersionFixtures.BASELINE_PACKAGES);

  @Nested
  class Rendering {
    @Test
    void restoresAStaleBlockAndPreservesEverythingElse() {
      var properties = VersionProperties.parse(VersionFixtures.staleProperties());

      assertThat(properties.tag())
          .isEqualTo("v1.41.0");

      assertThat(properties.trackedPackages())
          .extracting(TrackedPackage::name)
          .containsExactlyElementsOf(VersionFixtures.BASELINE_PACKAGES);

      assertThat(properties.render(BASELINE))
          .isEqualTo(VersionFixtures.expectedProperties());
    }

    @Test
    void rendersTheSameContentWhenTheBlockIsAlreadyCurrent() {
      assertThat(VersionProperties.parse(VersionFixtures.expectedProperties()).render(BASELINE))
          .isEqualTo(VersionFixtures.expectedProperties());
    }

    @Test
    void restoresADeletedLine() {
      var withoutWcwidth = VersionFixtures.expectedProperties().replace("wcwidthVersion=0.9.5\n", "");

      assertThat(VersionProperties.parse(withoutWcwidth).render(BASELINE))
          .isEqualTo(VersionFixtures.expectedProperties());
    }

    @Test
    void preservesCrLfLineEndings() {
      var stale = VersionFixtures.withCrLf(VersionFixtures.staleProperties());

      assertThat(VersionProperties.parse(stale).render(BASELINE))
          .isEqualTo(VersionFixtures.withCrLf(VersionFixtures.expectedProperties()))
          .doesNotContain("\r\r")
          .doesNotContainPattern("[^\r]\n");
    }

    @Test
    void preservesAFinalLineWithoutATerminator() {
      var stale = VersionFixtures.staleProperties().stripTrailing();
      var expected = VersionFixtures.expectedProperties().stripTrailing();

      assertThat(VersionProperties.parse(stale).render(BASELINE))
          .isEqualTo(expected);
    }

    @Test
    void ignoresCommentedOutProperties() {
      var content = VersionFixtures.expectedProperties() + "# wcwidthVersion=0.0.1\n! doclingServeTag=v0.0.1\n";

      assertThat(VersionProperties.parse(content).tag())
          .isEqualTo("v1.41.0");
    }

    @Test
    void updatesTagAndPackageVersionsTogetherWhilePreservingEverythingElse() {
      var properties = VersionProperties.parse(VersionFixtures.staleProperties());

      assertThat(properties.render("v1.42.0", BASELINE))
          .isEqualTo(VersionFixtures.expectedProperties().replace("doclingServeTag=v1.41.0", "doclingServeTag=v1.42.0"));
    }

    @Test
    void rejectsInvalidTargetTagWhenRendering() {
      var properties = VersionProperties.parse(VersionFixtures.expectedProperties());

      assertThatThrownBy(() -> properties.render("../main", BASELINE))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("'../main' is not a valid value for doclingServeTag");
    }
  }

  @Nested
  class Validation {
    @Test
    void failsWhenTheTagOrTheListIsMissingOrDuplicated() {
      var expected = VersionFixtures.expectedProperties();

      assertThatThrownBy(() -> VersionProperties.parse(expected.replace("doclingServeTag=v1.41.0\n", "")))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("Expected 'doclingServeTag'");

      assertThatThrownBy(() -> VersionProperties.parse(expected + "doclingServeTag=v1.42.0\n"))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("defined more than once");

      assertThatThrownBy(() -> VersionProperties.parse(expected.replace("doclingServeTrackedPackages=docling-slim,docling-core,tabulate,wcwidth\n", "")))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("Expected 'doclingServeTrackedPackages'");
    }

    @Test
    void failsForATagThatIsNotAReleaseName() {
      var content = VersionFixtures.expectedProperties().replace("doclingServeTag=v1.41.0", "doclingServeTag=../main");

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("'../main' is not a valid value for doclingServeTag");
    }

    @Test
    void failsForAnEmptyEntryInTheTrackedList() {
      var content = VersionFixtures.expectedProperties().replace("tabulate,wcwidth", "tabulate,,wcwidth");

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("not a valid Python package name");
    }

    @Test
    void failsForDuplicateTrackedNames() {
      var content = VersionFixtures.expectedProperties().replace("tabulate,wcwidth", "tabulate,wcwidth,WCWidth");

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("'wcwidth' is tracked more than once");
    }

    @Test
    void failsForDistinctNamesThatDeriveOneProperty() {
      var content = VersionFixtures.expectedProperties().replace("tabulate,wcwidth", "foo-1,foo1");

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("foo1Version");
    }

    @Test
    void failsWhenAPropertyIsDuplicatedInFile() {
      var content = VersionFixtures.expectedProperties() + "wcwidthVersion=0.0.1\n";

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("wcwidthVersion")
          .hasMessageContaining("defined more than once");
    }
  }

  @Nested
  class Differences {
    @Test
    void isEmptyForTheCorrectedBaseline() {
      assertThat(VersionProperties.parse(VersionFixtures.expectedProperties()).differences(BASELINE))
          .isEmpty();
    }

    @Test
    void reportsStaleValues() {
      assertThat(VersionProperties.parse(VersionFixtures.staleProperties()).differences(BASELINE))
          .containsExactly(
              "stale doclingSlimVersion=2.100.0, expected 2.155.0", "stale tabulateVersion=0.9.0, expected 0.10.0", "stale wcwidthVersion=0.9.4, expected 0.9.5"
          );
    }

    @Test
    void reportsMissingKeys() {
      var content = VersionFixtures.expectedProperties().replace("wcwidthVersion=0.9.5\n", "");

      assertThat(VersionProperties.parse(content).differences(BASELINE))
          .containsExactly("missing wcwidthVersion=0.9.5");
    }

    @Test
    void doesNotChangeTheContentWhenVerifying() {
      var properties = VersionProperties.parse(VersionFixtures.staleProperties());

      assertThat(properties.differences(BASELINE))
          .isNotEmpty();

      assertThat(properties.render(BASELINE))
          .isEqualTo(VersionFixtures.expectedProperties());
    }
  }
}
