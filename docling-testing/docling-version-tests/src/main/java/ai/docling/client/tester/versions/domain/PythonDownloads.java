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
 * Only stable, default-variant CPython builds count. A patch release qualifies only when it can be downloaded for every platform in
 * {@link #REQUIRED_PLATFORMS}, so a patch that python-build-standalone has published for some platforms only is never selected.
 */
public final class PythonDownloads {
  /**
   * The platforms the build runs on, which are the platforms the build downloads a uv archive for.
   */
  static final List<Platform> REQUIRED_PLATFORMS = List.of(
      new Platform("darwin", "aarch64", "none"), new Platform("darwin", "x86_64", "none"), new Platform("linux", "x86_64", "gnu"), new Platform("linux", "aarch64", "gnu"), new Platform("windows", "x86_64", "none"), new Platform("windows", "aarch64", "none")
  );

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final String uvVersion;
  private final List<Build> builds;

  private PythonDownloads(String uvVersion, List<Build> builds) {
    this.uvVersion = uvVersion;
    this.builds = builds;
  }

  /**
   * @throws MalformedPythonVersionException if the content is not a JSON object of downloads
   */
  public static PythonDownloads parse(String uvVersion, String json) {
    try {
      var root = MAPPER.readTree(json);

      if ((root == null) || !root.isObject()) {
        throw new MalformedPythonVersionException("Malformed Python download metadata for uv %s: expected a JSON object".formatted(uvVersion));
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
      throw new MalformedPythonVersionException("Malformed Python download metadata for uv %s: %s".formatted(uvVersion, e.getOriginalMessage()));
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
    var isStableCpython = "cpython".equals(text(node, "name")) && node.path("variant").isNull() && (text(node, "prerelease") != null) && text(node, "prerelease").isEmpty();
    var major = node.path("major");
    var minor = node.path("minor");
    var patch = node.path("patch");
    var arch = node.path("arch").path("family");

    if (!isStableCpython || !major.canConvertToInt() || !minor.canConvertToInt() || !patch.canConvertToInt() || !arch.isTextual()) {
      return Optional.empty();
    }

    return Optional.of(new Build(
        "%d.%d".formatted(major.asInt(), minor.asInt()), patch.asInt(), new Platform(String.valueOf(text(node, "os")), arch.asText(), String.valueOf(text(node, "libc")))
    ));
  }

  private static String text(JsonNode node, String field) {
    var value = node.path(field);

    return value.isTextual() ? value.asText() : null;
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
