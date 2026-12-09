package ai.docling.client.tester.versions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import ai.docling.client.tester.domain.TagTestResult;
import ai.docling.client.tester.domain.TagTestResult.Result;
import ai.docling.client.tester.domain.TagsTestResults;

class TagSelectionTests {
  @Test
  void ordersVersionsNumericallyRatherThanLexicographically() {
    var results = resultsOf(
        passed("v1.9.0"), passed("v1.10.0"), failed("v1.11.0"), failed("v1.9.1")
    );

    assertThat(TagSelection.select("v1.8.0", results))
        .satisfies(selection -> assertThat(selection.currentTag()).isEqualTo("v1.8.0"))
        .satisfies(selection -> assertThat(selection.selectedTag()).isEqualTo("v1.10.0"))
        .satisfies(selection -> assertThat(selection.isBump()).isTrue())
        .satisfies(selection -> assertThat(selection.newerFailedTags()).containsExactly("v1.9.1", "v1.11.0"));
  }

  @Test
  void selectsNewestPassingTagAndRecordsNewerFailedTagAboveIt() {
    var results = resultsOf(
        passed("v1.41.0"), passed("v1.42.0"), failed("v1.43.0"), failed("v1.44.0")
    );

    assertThat(TagSelection.select("v1.41.0", results))
        .satisfies(selection -> assertThat(selection.selectedTag()).isEqualTo("v1.42.0"))
        .satisfies(selection -> assertThat(selection.isBump()).isTrue())
        .satisfies(selection -> assertThat(selection.newerFailedTags()).containsExactly("v1.43.0", "v1.44.0"));
  }

  @Test
  void ignoresPassingAndFailingTagsInDifferentMajors() {
    var results = resultsOf(
        passed("v0.16.1"), passed("v2.0.0"), failed("v2.1.0"), passed("v1.41.0")
    );

    assertThat(TagSelection.select("v1.41.0", results))
        .satisfies(selection -> assertThat(selection.selectedTag()).isEqualTo("v1.41.0"))
        .satisfies(selection -> assertThat(selection.isBump()).isFalse())
        .satisfies(selection -> assertThat(selection.newerFailedTags()).isEmpty());
  }

  @Test
  void ignoresPrereleasesBuildMetadataAndNonSemverTags() {
    var results = resultsOf(
        passed("v1.42.0-rc.1"), passed("v1.42.0-alpha1"), passed("v1.42.0+build.1"), failed("v1.43.0-rc.1"), passed("1.42.0")
    );

    assertThat(TagSelection.select("v1.41.0", results))
        .satisfies(selection -> assertThat(selection.selectedTag()).isEqualTo("v1.41.0"))
        .satisfies(selection -> assertThat(selection.isBump()).isFalse())
        .satisfies(selection -> assertThat(selection.newerFailedTags()).isEmpty());

    assertThat(TagSelection.select("v1.41.0", resultsOf(passed("latest"))))
        .satisfies(selection -> assertThat(selection.selectedTag()).isEqualTo("v1.41.0"))
        .satisfies(selection -> assertThat(selection.isBump()).isFalse())
        .satisfies(selection -> assertThat(selection.newerFailedTags()).isEmpty());
  }

  @Test
  void keepsCurrentPinForOlderOnlyResults() {
    var results = resultsOf(
        passed("v1.39.0"), passed("v1.40.0"), failed("v1.38.0")
    );

    assertThat(TagSelection.select("v1.41.0", results))
        .satisfies(selection -> assertThat(selection.selectedTag()).isEqualTo("v1.41.0"))
        .satisfies(selection -> assertThat(selection.isBump()).isFalse())
        .satisfies(selection -> assertThat(selection.newerFailedTags()).isEmpty());
  }

  @Test
  void keepsCurrentPinWhenNoNewerTagsPass() {
    var results = resultsOf(
        passed("v1.41.0"), failed("v1.42.0"), failed("v1.43.0")
    );

    assertThat(TagSelection.select("v1.41.0", results))
        .satisfies(selection -> assertThat(selection.selectedTag()).isEqualTo("v1.41.0"))
        .satisfies(selection -> assertThat(selection.isBump()).isFalse())
        .satisfies(selection -> assertThat(selection.newerFailedTags()).containsExactly("v1.42.0", "v1.43.0"));
  }

  @Test
  void keepsCurrentPinForEmptyResults() {
    var results = new TagsTestResults("ghcr.io", "docling-project/docling-serve", List.of());

    assertThat(TagSelection.select("v1.41.0", results))
        .satisfies(selection -> assertThat(selection.selectedTag()).isEqualTo("v1.41.0"))
        .satisfies(selection -> assertThat(selection.isBump()).isFalse())
        .satisfies(selection -> assertThat(selection.newerFailedTags()).isEmpty());
  }

  @Test
  void rejectsNonStableCurrentPin() {
    var results = new TagsTestResults("ghcr.io", "docling-project/docling-serve", List.of());

    assertThatThrownBy(() -> TagSelection.select("v1.41.0-rc.1", results))
        .isInstanceOf(VersionPropertiesException.class)
        .hasMessageContaining("v1.41.0-rc.1");
  }

  private static TagsTestResults resultsOf(TagTestResult... entries) {
    return new TagsTestResults("ghcr.io", "docling-project/docling-serve", List.of(entries));
  }

  private static TagTestResult passed(String tag) {
    return TagTestResult.builder()
        .tag(tag)
        .result(Result.success("Passed"))
        .build();
  }

  private static TagTestResult failed(String tag) {
    return TagTestResult.builder()
        .tag(tag)
        .result(Result.failure("Failed", new RuntimeException("boom")))
        .build();
  }
}
