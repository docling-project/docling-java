package ai.docling.client.tester.versions.domain;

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

  private static final Pattern MINOR = Pattern.compile("\\d+\\.\\d+");

  /**
   * Reads the Python minor from the content of a {@code .python-version} file.
   *
   * @throws MalformedPythonVersionException if the content is not a single {@code major.minor} version
   */
  public static String parseMinor(String tag, String content) {
    var minor = content.strip();

    if (!MINOR.matcher(minor).matches()) {
      throw new MalformedPythonVersionException("Malformed .python-version for tag %s: expected a major.minor version such as 3.12, found '%s'".formatted(tag, minor));
    }

    return minor;
  }
}
