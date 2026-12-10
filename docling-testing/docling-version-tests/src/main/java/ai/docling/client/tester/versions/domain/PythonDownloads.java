package ai.docling.client.tester.versions.domain;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The CPython builds that one uv release can download, read from the {@code download-metadata.json} that uv embeds.
 * <p>
 * Only stable, default-variant CPython builds for the baseline CPU of each architecture count. A patch release qualifies only when it can be downloaded for every platform in
 * {@link #REQUIRED_PLATFORMS}, so a patch that python-build-standalone has published for some platforms only is never selected.
 */
public final class PythonDownloads {
  /**
   * The platforms the build runs on, which are the platforms the build downloads a uv archive for. Keep this list in step with
   * {@code UvRelease.assetFor} and {@code uv-checksums.properties} in {@code buildSrc} ({@code ai.docling.gradle.python}): a platform added there
   * needs a Python patch release that uv can download for it.
   */
  // @formatter:off
  static final List<Platform> REQUIRED_PLATFORMS = List.of(
      new Platform("darwin", "aarch64", "none"),
      new Platform("darwin", "x86_64", "none"),
      new Platform("linux", "x86_64", "gnu"),
      new Platform("linux", "aarch64", "gnu"),
      new Platform("windows", "x86_64", "none"),
      new Platform("windows", "aarch64", "none")
  );
  // @formatter:on

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final String uvVersion;
  private final List<Build> builds;

  private PythonDownloads(String uvVersion, List<Build> builds) {
    this.uvVersion = uvVersion;
    this.builds = builds;
  }

  /**
   * @throws MalformedPythonDownloadsException if the content is not a JSON object of downloads
   */
  public static PythonDownloads parse(String uvVersion, String json) {
    try {
      var root = MAPPER.readTree(json);

      if ((root == null) || !root.isObject()) {
        throw new MalformedPythonDownloadsException("Malformed Python download metadata for uv %s: expected a JSON object".formatted(uvVersion));
      }

      var builds = root.properties()
          .stream()
          .map(Map.Entry::getValue)
          .map(PythonDownloads::toBuild)
          .flatMap(Optional::stream)
          .toList();

      return new PythonDownloads(uvVersion, builds);
    }
    catch (JsonProcessingException e) {
      throw new MalformedPythonDownloadsException("Malformed Python download metadata for uv %s: %s".formatted(uvVersion, e.getOriginalMessage()));
    }
  }

  /**
   * The newest patch release of {@code minor} (such as {@code 3.12}) that uv can download on every required platform.
   *
   * @return the full version, such as {@code 3.12.16}
   * @throws PythonVersionNotDownloadableException if no stable patch release of {@code minor} is available on every required platform
   */
  public String newestPatch(String minor) {
    var patchesByPlatform = this.builds.stream()
        .filter(build -> build.minor().equals(minor))
        .collect(Collectors.groupingBy(Build::platform, Collectors.mapping(Build::patch, Collectors.toSet())));
    var commonPatches = REQUIRED_PLATFORMS.stream()
        .map(platform -> patchesByPlatform.getOrDefault(platform, Set.of()))
        .reduce((left, right) -> left.stream()
            .filter(right::contains)
            .collect(Collectors.toSet()))
        .orElseGet(Set::of);

    return commonPatches.stream()
        .max(Comparator.naturalOrder())
        .map(patch -> "%s.%d".formatted(minor, patch))
        .orElseThrow(() -> new PythonVersionNotDownloadableException(
            "uv %s cannot download a stable CPython %s release for all of %s. Use a newer uv, or a Python version that uv supports."
                .formatted(this.uvVersion, minor, describe(REQUIRED_PLATFORMS))));
  }

  private static String describe(Collection<Platform> platforms) {
    return platforms.stream()
        .map(platform -> "%s-%s".formatted(platform.os(), platform.arch()))
        .collect(Collectors.joining(", "));
  }

  private static Optional<Build> toBuild(JsonNode node) {
    return Optional.of(node)
        .filter(PythonDownloads::isStableDefaultCpython)
        .filter(PythonDownloads::hasVersionAndArch)
        .map(PythonDownloads::newBuild);
  }

  private static boolean isStableDefaultCpython(JsonNode node) {
    var variant = node.path("variant");

    // uv writes "variant": null for the default build; an absent field means the same, should uv stop writing it
    return text(node, "name").filter("cpython"::equals).isPresent() && (variant.isMissingNode() || variant.isNull()) && text(node, "prerelease").filter(String::isEmpty)
        .isPresent();
  }

  private static boolean hasVersionAndArch(JsonNode node) {
    var arch = node.path("arch");
    var archVariant = arch.path("variant");

    // A CPU-specific build (x86_64 v2, v3, v4) doesn't run on every CPU of its family, so only the baseline build counts
    return node.path("major").canConvertToInt() && node.path("minor").canConvertToInt() && node.path("patch").canConvertToInt() && arch.path("family")
        .isTextual() && (archVariant.isMissingNode() || archVariant.isNull());
  }

  private static Build newBuild(JsonNode node) {
    var minor = "%d.%d".formatted(node.path("major").asInt(), node.path("minor").asInt());
    var platform = new Platform(text(node, "os").orElse("null"), node.path("arch").path("family").asText(), text(node, "libc").orElse("null"));

    return new Build(minor, node.path("patch").asInt(), platform);
  }

  private static Optional<String> text(JsonNode node, String field) {
    return Optional.of(node.path(field))
        .filter(JsonNode::isTextual)
        .map(JsonNode::asText);
  }

  record Platform(
      String os,
      String arch,
      String libc) {
  }

  private record Build(
      String minor,
      int patch,
      Platform platform) {
  }
}
