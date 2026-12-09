package ai.docling.client.tester.versions.domain;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.semver4j.Semver;

import ai.docling.client.tester.domain.TagTestResult.Result.Status;
import ai.docling.client.tester.domain.TagsTestResults;

/**
 * Outcome of selecting the effective Docling Serve tag from compatibility test results relative to the pinned tag.
 */
public record TagSelection(
    String currentTag,
    String selectedTag,
    List<String> newerFailedTags) {
  private static final Pattern STABLE_TAG = Pattern.compile("^v(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)$");

  public TagSelection {
    newerFailedTags = List.copyOf(newerFailedTags);
  }

  public boolean isBump() {
    return !this.selectedTag.equals(this.currentTag);
  }

  /**
   * Selects the newest passing stable {@code vMAJOR.MINOR.PATCH} tag in the pinned major strictly newer than {@code currentTag},
   * or keeps {@code currentTag} if none passed. Also records all same-major stable failed tags strictly newer than {@code currentTag}
   * in ascending numeric semver order.
   */
  public static TagSelection select(String currentTag, TagsTestResults results) {
    var currentSemver = parseStableTag(currentTag)
        .orElseThrow(() -> new VersionPropertiesException("Pinned doclingServeTag '%s' is not a stable vMAJOR.MINOR.PATCH tag".formatted(currentTag)));
    var pinnedMajor = currentSemver.getMajor();

    var newerSameMajor = results.results().stream()
        .flatMap(entry -> parseStableTag(entry.tag())
            .filter(version -> (version.getMajor() == pinnedMajor) && (version.compareTo(currentSemver) > 0))
            .map(version -> new CandidateTag(entry.tag(), version, entry.result().status()))
            .stream())
        .toList();

    var selectedTag = newerSameMajor.stream()
        .filter(candidate -> candidate.status() == Status.SUCCESS)
        .max(Comparator.comparing(CandidateTag::version))
        .map(CandidateTag::tag)
        .orElse(currentTag);

    var newerFailedTags = newerSameMajor.stream()
        .filter(candidate -> candidate.status() == Status.FAILURE)
        .sorted(Comparator.comparing(CandidateTag::version))
        .map(CandidateTag::tag)
        .distinct()
        .toList();

    return new TagSelection(currentTag, selectedTag, newerFailedTags);
  }

  private static Optional<Semver> parseStableTag(String tag) {
    return Optional.ofNullable(tag)
        .filter(value -> STABLE_TAG.matcher(value).matches())
        .map(value -> Semver.parse(value.substring(1)));
  }

  private record CandidateTag(
      String tag,
      Semver version,
      Status status) {
  }
}
