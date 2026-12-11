package ai.docling.client.tester.versions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import ai.docling.client.tester.versions.VersionFixtures;

class VersionPropertiesTests {
  private static final ResolvedVersions BASELINE = VersionFixtures.resolve(VersionFixtures.lockfile(), VersionFixtures.BASELINE_PACKAGES);
  private static final String LIST_LINE = "doclingServeTrackedPackages=docling-slim,docling-core,tabulate,wcwidth";
  private static final String GENERATED_LINES = "(?m)^[A-Za-z]+Version=.*\\R";

  private static String withTrackedList(String content, List<String> names) {
    return content.replace(LIST_LINE, "doclingServeTrackedPackages=" + String.join(",", names));
  }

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
    void failsWhenTheTagIsMissing() {
      var content = VersionFixtures.expectedProperties().replace("doclingServeTag=v1.41.0\n", "");

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("Expected 'doclingServeTag'");
    }

    @Test
    void failsWhenTheTagIsDuplicated() {
      var content = VersionFixtures.expectedProperties() + "doclingServeTag=v1.42.0\n";

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("defined more than once");
    }

    @Test
    void failsWhenTheTrackedListIsMissing() {
      var content = VersionFixtures.expectedProperties().replace(LIST_LINE + "\n", "");

      assertThatThrownBy(() -> VersionProperties.parse(content))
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
    void failsForAMalformedUnicodeEscape() {
      var content = VersionFixtures.expectedProperties() + "someOther=\\uZZZZ\n";

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("Failed to load properties")
          .hasCauseInstanceOf(IllegalArgumentException.class);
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
  class GeneratedBlock {
    @Test
    void removesPropertiesOfPackagesNoLongerTracked() {
      var names = List.of("docling-slim", "docling-core", "tabulate");
      var content = withTrackedList(VersionFixtures.expectedProperties(), names);

      assertThat(VersionProperties.parse(content).render(VersionFixtures.resolve(VersionFixtures.lockfile(), names)))
          .isEqualTo(content.replace("wcwidthVersion=0.9.5\n", ""));
    }

    @Test
    void writesTheBlockInTrackedListOrder() {
      var names = List.of("wcwidth", "docling-slim", "docling-core", "tabulate");
      var content = withTrackedList(VersionFixtures.expectedProperties(), names);

      assertThat(VersionProperties.parse(content).render(VersionFixtures.resolve(VersionFixtures.lockfile(), names)))
          .contains("""
              # BEGIN generated Docling Serve versions
              # Do not edit these values by hand. The next run will overwrite them.
              doclingServePythonVersion=3.12
              pythonVersion=3.12.16
              wcwidthVersion=0.9.5
              doclingSlimVersion=2.155.0
              doclingCoreVersion=2.108.0
              tabulateVersion=0.10.0
              # END generated Docling Serve versions
              """);
    }

    @Test
    void insertsIntoAnEmptyBlockBetweenTheMarkers() {
      var content = VersionFixtures.expectedProperties().replaceAll(GENERATED_LINES, "");

      assertThat(VersionProperties.parse(content).render(BASELINE))
          .isEqualTo(VersionFixtures.expectedProperties());
    }

    @Test
    void restoresAnEditedNoticeComment() {
      var content = VersionFixtures.expectedProperties().replace(VersionProperties.BLOCK_NOTICE, "# hand edited");

      assertThat(VersionProperties.parse(content).render(BASELINE))
          .isEqualTo(VersionFixtures.expectedProperties());
    }

    @Test
    void toleratesExtraWhitespaceAroundTheMarkersAndKeepsThem() {
      var content = VersionFixtures.expectedProperties()
          .replace(VersionProperties.BLOCK_BEGIN, "  #  BEGIN generated Docling Serve versions  ")
          .replace(VersionProperties.BLOCK_END, "#END generated Docling Serve versions\t");
      var properties = VersionProperties.parse(content);

      assertThat(properties.render(BASELINE))
          .isEqualTo(content);

      assertThat(properties.differences(BASELINE))
          .isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "'# BEGIN generated Docling Serve versions', found 0 and 1",
        "'# END generated Docling Serve versions', found 1 and 0"
    })
    void failsWhenAMarkerIsMissing(String marker, String counts) {
      var content = VersionFixtures.expectedProperties().replace(marker + "\n", "");

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining(counts)
          .hasMessageContaining("Restore both marker lines");
    }

    @Test
    void failsWhenAMarkerIsDuplicated() {
      var content = VersionFixtures.expectedProperties() + VersionProperties.BLOCK_BEGIN + "\n";

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("found 2 and 1");
    }

    @Test
    void failsWhenTheMarkersAreReversed() {
      var content = VersionFixtures.expectedProperties()
          .replace(VersionProperties.BLOCK_BEGIN, "@@")
          .replace(VersionProperties.BLOCK_END, VersionProperties.BLOCK_BEGIN)
          .replace("@@", VersionProperties.BLOCK_END);

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("followed by exactly one");
    }

    @Test
    void failsBeforeAnyLookupWhenAGeneratedPropertyAlsoExistsOutsideTheBlock() {
      var content = "pydanticVersion=pinned-elsewhere\n" + withTrackedList(VersionFixtures.expectedProperties(), List
          .of("docling-slim", "docling-core", "tabulate", "wcwidth", "pydantic"));

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("'pydanticVersion', derived from tracked package 'pydantic', is already defined outside the generated block");
    }

    @Test
    void failsWhenTheTagIsDefinedInsideTheBlock() {
      var content = VersionFixtures.expectedProperties()
          .replace("doclingServeTag=v1.41.0\n", "")
          .replace(VersionProperties.BLOCK_NOTICE + "\n", VersionProperties.BLOCK_NOTICE + "\ndoclingServeTag=v1.41.0\n");

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("'doclingServeTag' must be defined outside the generated block");
    }
  }

  @Nested
  class PropertySyntax {
    @ParameterizedTest
    @ValueSource(strings = {
        "doclingServeTag v1.41.0",
        "doclingServeTag\tv1.41.0"
    })
    void rejectsAWhitespaceSeparatedTag(String tagLine) {
      var content = VersionFixtures.expectedProperties().replace("doclingServeTag=v1.41.0", tagLine);

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("must be written on a single line as doclingServeTag=<tag>");
    }

    @Test
    void rejectsATagSplitAcrossLines() {
      var content = VersionFixtures.expectedProperties().replace("doclingServeTag=v1.41.0", "doclingServeTag=v1.41.\\\n    0");

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("must be written on a single line");
    }

    @Test
    void keepsAColonSeparatorWhenBumpingTheTag() {
      var content = VersionFixtures.expectedProperties().replace("doclingServeTag=v1.41.0", "doclingServeTag : v1.41.0");

      assertThat(VersionProperties.parse(content).render("v1.42.0", BASELINE))
          .isEqualTo(content.replace("doclingServeTag : v1.41.0", "doclingServeTag : v1.42.0"));
    }

    @Test
    void reportsAndReplacesAWhitespaceSeparatedGeneratedProperty() {
      var properties = VersionProperties.parse(VersionFixtures.expectedProperties().replace("wcwidthVersion=0.9.5", "wcwidthVersion 0.9.4"));

      assertThat(properties.differences(BASELINE))
          .containsExactly("stale wcwidthVersion=0.9.4, expected 0.9.5");

      assertThat(properties.render(BASELINE))
          .isEqualTo(VersionFixtures.expectedProperties());
    }

    @Test
    void acceptsATrackedListSplitAcrossLines() {
      var content = VersionFixtures.expectedProperties().replace(LIST_LINE, "doclingServeTrackedPackages=docling-slim,docling-core,\\\n    tabulate,wcwidth");
      var properties = VersionProperties.parse(content);

      assertThat(properties.trackedPackages())
          .extracting(TrackedPackage::name)
          .containsExactlyElementsOf(VersionFixtures.BASELINE_PACKAGES);

      assertThat(properties.render(BASELINE))
          .isEqualTo(content);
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
              "stale doclingServePythonVersion=3.11, expected 3.12", "stale pythonVersion=3.11.9, expected 3.12.16", "stale doclingSlimVersion=2.100.0, expected 2.155.0", "stale tabulateVersion=0.9.0, expected 0.10.0", "stale wcwidthVersion=0.9.4, expected 0.9.5"
          );
    }

    @Test
    void reportsAMissingPythonVersion() {
      var content = VersionFixtures.expectedProperties().replace("pythonVersion=3.12.16\n", "");

      assertThat(VersionProperties.parse(content).differences(BASELINE))
          .containsExactly("missing pythonVersion=3.12.16");
    }

    @Test
    void reportsAHandSetPythonVersionThatIsStale() {
      var content = VersionFixtures.expectedProperties().replace("pythonVersion=3.12.16", "pythonVersion=3.12.3");

      assertThat(VersionProperties.parse(content).differences(BASELINE))
          .containsExactly("stale pythonVersion=3.12.3, expected 3.12.16");
    }

    @Test
    void reportsAPythonPatchThatMovedOnToANewMinor() {
      var moved = new ResolvedVersions(new ResolvedPython("3.13", "3.13.6"), BASELINE.packages());

      assertThat(VersionProperties.parse(VersionFixtures.expectedProperties()).differences(moved))
          .containsExactly("stale doclingServePythonVersion=3.12, expected 3.13", "stale pythonVersion=3.12.16, expected 3.13.6");
    }

    @Test
    void rejectsAHandSetPythonVersionOutsideTheBlock() {
      var content = VersionFixtures.expectedProperties().replace("pythonVersion=3.12.16\n", "") + "pythonVersion=3.12.16\n";

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("'pythonVersion' is generated")
          .hasMessageContaining("Remove the hand-set line");

      // With the old hand-set line next to a generated one, the duplicate is reported first.
      assertThatThrownBy(() -> VersionProperties.parse("pythonVersion=3.12.16\n" + VersionFixtures.expectedProperties()))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("'pythonVersion' is defined more than once");
    }

    @Test
    void rejectsATrackedPackageThatDerivesAPythonVersionProperty() {
      var content = VersionFixtures.expectedProperties().replace(LIST_LINE, LIST_LINE + ",python");

      assertThatThrownBy(() -> VersionProperties.parse(content))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("pythonVersion")
          .hasMessageContaining("Python version property");
    }

    @Test
    void reportsMissingKeys() {
      var content = VersionFixtures.expectedProperties().replace("wcwidthVersion=0.9.5\n", "");

      assertThat(VersionProperties.parse(content).differences(BASELINE))
          .containsExactly("missing wcwidthVersion=0.9.5");
    }

    @Test
    void reportsPropertiesOfPackagesNoLongerTracked() {
      var names = List.of("docling-slim", "docling-core", "tabulate");
      var content = withTrackedList(VersionFixtures.expectedProperties(), names);

      assertThat(VersionProperties.parse(content).differences(VersionFixtures.resolve(VersionFixtures.lockfile(), names)))
          .containsExactly("unexpected wcwidthVersion=0.9.5 (no longer tracked)");
    }

    @Test
    void reportsABlockThatIsNotInTrackedListOrder() {
      var names = List.of("wcwidth", "docling-slim", "docling-core", "tabulate");
      var content = withTrackedList(VersionFixtures.expectedProperties(), names);

      assertThat(VersionProperties.parse(content).differences(VersionFixtures.resolve(VersionFixtures.lockfile(), names)))
          .containsExactly("the generated block is not in tracked-list order or was edited by hand");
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
