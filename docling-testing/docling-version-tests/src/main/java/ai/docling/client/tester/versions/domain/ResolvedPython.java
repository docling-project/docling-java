package ai.docling.client.tester.versions.domain;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Python versions kept in the generated block: the {@code major.minor} that Docling Serve uses, and the newest patch release of it that uv can
 * download on every supported platform.
 *
 * @param minor the {@code major.minor} from the {@code .python-version} of the Docling Serve release
 * @param patch the exact {@code major.minor.patch} for the build-time Python generators
 */
public record ResolvedPython(
    String minor,
    String patch) {
  public static final String MINOR_PROPERTY = "doclingServePythonVersion";
  public static final String PATCH_PROPERTY = "pythonVersion";

  // A major.minor version, optionally with a patch release, which is dropped
  private static final Pattern VERSION = Pattern.compile("(\\d+\\.\\d+)(?:\\.\\d+)?");

  /**
   * Reads the Python minor from the content of a {@code .python-version} file. Blank lines and {@code #} comments are skipped, and a patch release
   * ({@code 3.12.4}) is reduced to its minor.
   *
   * @throws MalformedPythonVersionException if the content is not a single {@code major.minor} or {@code major.minor.patch} version
   */
  public static String parseMinor(String tag, String content) {
    var versionLines = content.lines()
        .map(String::strip)
        .filter(line -> !line.isEmpty() && !line.startsWith("#"))
        .toList();

    return Optional.of(versionLines)
        .filter(lines -> lines.size() == 1)
        .map(List::getFirst)
        .map(VERSION::matcher)
        .filter(Matcher::matches)
        .map(matcher -> matcher.group(1))
        .orElseThrow(() -> new MalformedPythonVersionException(
            "Malformed .python-version for tag %s: expected a major.minor version such as 3.12, found '%s'".formatted(tag, content.strip())));
  }
}
