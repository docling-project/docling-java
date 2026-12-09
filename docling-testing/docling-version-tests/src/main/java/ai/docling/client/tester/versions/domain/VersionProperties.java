package ai.docling.client.tester.versions.domain;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The root {@code gradle.properties} content, viewed as the Docling Serve tag, the tracked package list, and the generated version properties.
 * Everything outside the tracked version properties is carried over byte for byte.
 * <p>
 * Note: {@link java.util.Properties} is used for reading properties compliant with Java properties format. However, storing via
 * {@code Properties.store()} is avoided to preserve existing comments, formatting, line endings, and file ordering.
 */
public final class VersionProperties {
  static final String TAG_KEY = "doclingServeTag";
  static final String TRACKED_PACKAGES_KEY = "doclingServeTrackedPackages";

  private static final Pattern TAG = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");

  private final String content;
  private final Properties properties;
  private final String tag;
  private final List<TrackedPackage> trackedPackages;

  private VersionProperties(String content) {
    this.content = content;
    this.properties = new Properties() {
      @Override
      public synchronized Object put(Object key, Object value) {
        var previous = super.put(key, value);

        if (previous != null) {
          throw new VersionPropertiesException("Property '%s' is defined more than once in the properties file".formatted(key));
        }

        return previous;
      }
    };

    try {
      this.properties.load(new StringReader(content));
    }
    catch (IOException e) {
      throw new VersionPropertiesException("Failed to load properties: %s".formatted(e.getMessage()), e);
    }

    var rawTag = this.properties.getProperty(TAG_KEY);

    if ((rawTag == null) || rawTag.isBlank()) {
      throw new VersionPropertiesException("Expected '%s' property in properties file".formatted(TAG_KEY));
    }

    this.tag = rawTag.strip();

    if (!TAG.matcher(this.tag).matches()) {
      throw new VersionPropertiesException("'%s' is not a valid value for %s".formatted(this.tag, TAG_KEY));
    }

    var trackedPackagesRaw = this.properties.getProperty(TRACKED_PACKAGES_KEY);

    if ((trackedPackagesRaw == null) || trackedPackagesRaw.isBlank()) {
      throw new VersionPropertiesException("Expected '%s' property in properties file".formatted(TRACKED_PACKAGES_KEY));
    }

    this.trackedPackages = TrackedPackage.listOf(parseList(trackedPackagesRaw.strip()));
  }

  public static VersionProperties parse(String content) {
    return new VersionProperties(content);
  }

  public String tag() {
    return this.tag;
  }

  public List<TrackedPackage> trackedPackages() {
    return this.trackedPackages;
  }

  public Properties properties() {
    return this.properties;
  }

  /**
   * Renders the complete file with the tracked package versions updated or inserted in the file.
   * Existing version property lines are updated in place, while any missing tracked versions are inserted
   * after the last existing version property (or immediately after {@code doclingServeTrackedPackages} if none exist yet).
   */
  public String render(List<ResolvedPackage> resolved) {
    return render(this.tag, resolved);
  }

  /**
   * Renders the complete file with {@code doclingServeTag} set to {@code targetTag} and the tracked package versions
   * updated or inserted in the file. When {@code targetTag} matches the current tag, the existing tag line is preserved byte for byte.
   */
  public String render(String targetTag, List<ResolvedPackage> resolved) {
    if ((targetTag == null) || !TAG.matcher(targetTag).matches()) {
      throw new VersionPropertiesException("'%s' is not a valid value for %s".formatted(targetTag, TAG_KEY));
    }

    var expectedValues = resolved.stream()
        .collect(Collectors.toMap(ResolvedPackage::propertyName, ResolvedPackage::version, (first, duplicate) -> first, LinkedHashMap::new));

    var newline = this.content.contains("\r\n") ? "\r\n" : "\n";
    var lines = this.content.split("\\R", -1);

    var existingIndices = new HashMap<String, Integer>();
    int trackedIdx = -1;
    int lastExistingIdx = -1;

    for (int i = 0; i < lines.length; i++) {
      var key = extractKey(lines[i]);

      if (key != null) {
        if (TRACKED_PACKAGES_KEY.equals(key)) {
          trackedIdx = i;
        }
        else if (expectedValues.containsKey(key)) {
          existingIndices.put(key, i);
          lastExistingIdx = Math.max(lastExistingIdx, i);
        }
      }
    }

    int insertionIdx = (lastExistingIdx != -1) ? lastExistingIdx : trackedIdx;
    var resultLines = new ArrayList<String>();
    var keysWritten = new HashSet<String>();

    for (int i = 0; i < lines.length; i++) {
      var line = lines[i];
      var key = extractKey(line);

      if (TAG_KEY.equals(key) && !this.tag.equals(targetTag)) {
        resultLines.add(TAG_KEY + "=" + targetTag);
      }
      else if ((key != null) && expectedValues.containsKey(key)) {
        resultLines.add(key + "=" + expectedValues.get(key));
        keysWritten.add(key);
      }
      else {
        resultLines.add(line);
      }

      if (i == insertionIdx) {
        for (var entry : expectedValues.entrySet()) {
          var expKey = entry.getKey();

          if (!existingIndices.containsKey(expKey) && !keysWritten.contains(expKey)) {
            resultLines.add(expKey + "=" + entry.getValue());
            keysWritten.add(expKey);
          }
        }
      }
    }

    return String.join(newline, resultLines);
  }

  /**
   * Compares the properties in the file with the expected versions and describes every difference.
   */
  public List<String> differences(List<ResolvedPackage> resolved) {
    var differences = new ArrayList<String>();

    for (var pkg : resolved) {
      var expKey = pkg.propertyName();
      var expectedVal = pkg.version();
      var actualVal = this.properties.getProperty(expKey);

      if (actualVal == null) {
        differences.add("missing %s=%s".formatted(expKey, expectedVal));
      }
      else if (!actualVal.equals(expectedVal)) {
        differences.add("stale %s=%s, expected %s".formatted(expKey, actualVal, expectedVal));
      }
    }

    return differences;
  }

  private static String extractKey(String line) {
    var trimmed = line.stripLeading();

    if (trimmed.startsWith("#") || trimmed.startsWith("!")) {
      return null;
    }

    int sep = -1;

    for (int c = 0; c < line.length(); c++) {
      char ch = line.charAt(c);

      if ((ch == '=') || (ch == ':')) {
        sep = c;
        break;
      }
    }

    return (sep != -1) ? line.substring(0, sep).strip() : null;
  }

  private static Stream<String> parseList(String value) {
    return Arrays.stream(value.split(",", -1))
        .map(String::strip);
  }
}
