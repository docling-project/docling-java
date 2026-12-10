package ai.docling.client.tester.versions.domain;

import java.io.IOException;
import java.io.StringReader;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * The root {@code gradle.properties} content, viewed as the Docling Serve tag, the tracked package list, and the generated block of Python and package versions.
 * <p>
 * The generated block is delimited by the {@link #BLOCK_BEGIN} and {@link #BLOCK_END} comment lines. Rendering regenerates everything between them,
 * in tracked-list order, so packages that are no longer tracked disappear. The only other line that is ever rewritten is the {@code doclingServeTag}
 * line. Every other byte of the file is carried over unchanged.
 * <p>
 * All reading goes through {@link java.util.Properties}. {@code Properties.store()} is not used because it would drop comments, ordering and line
 * endings.
 */
public final class VersionProperties {
  static final String TAG_KEY = "doclingServeTag";
  static final String TRACKED_PACKAGES_KEY = "doclingServeTrackedPackages";
  static final String BLOCK_BEGIN = "# BEGIN generated Docling Serve versions";
  static final String BLOCK_NOTICE = "# Do not edit these values by hand. The next run will overwrite them.";
  static final String BLOCK_END = "# END generated Docling Serve versions";

  private static final Set<String> RESERVED_PROPERTIES = Set.of(ResolvedPython.MINOR_PROPERTY, ResolvedPython.PATCH_PROPERTY);
  private static final Pattern TAG = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");
  private static final Pattern BLOCK_BEGIN_LINE = markerLine("BEGIN");
  private static final Pattern BLOCK_END_LINE = markerLine("END");

  // The tag line as the renderer rewrites it: the key, optional blanks, then '=' or ':'. Group 1 is everything before the value.
  private static final Pattern TAG_LINE = Pattern.compile("^([ \\t\\f]*%s[ \\t\\f]*[=:][ \\t\\f]*)(.*)$".formatted(TAG_KEY), Pattern.MULTILINE);
  private static final Pattern TRAILING_BACKSLASHES = Pattern.compile("\\\\+$");

  private final String content;
  private final String tag;
  private final List<TrackedPackage> trackedPackages;
  private final Block block;

  private VersionProperties(String content) {
    this.content = content;

    var properties = loadRejectingDuplicates(content);
    var rawTag = properties.getProperty(TAG_KEY);

    if ((rawTag == null) || rawTag.isBlank()) {
      throw new VersionPropertiesException("Expected '%s' property in properties file".formatted(TAG_KEY));
    }

    this.tag = rawTag.strip();

    if (!TAG.matcher(this.tag).matches()) {
      throw new VersionPropertiesException("'%s' is not a valid value for %s".formatted(this.tag, TAG_KEY));
    }

    requireSingleLineTag(content);

    var trackedPackagesRaw = properties.getProperty(TRACKED_PACKAGES_KEY);

    if ((trackedPackagesRaw == null) || trackedPackagesRaw.isBlank()) {
      throw new VersionPropertiesException("Expected '%s' property in properties file".formatted(TRACKED_PACKAGES_KEY));
    }

    this.trackedPackages = TrackedPackage.listOf(parseList(trackedPackagesRaw.strip()));
    this.block = Block.locate(content);

    requireManagedKeysOutsideTheBlock();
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

  /**
   * Renders the complete file with the generated block rebuilt from {@code resolved} for the current tag.
   */
  public String render(ResolvedVersions resolved) {
    return render(this.tag, resolved);
  }

  /**
   * Renders the complete file with {@code doclingServeTag} set to {@code targetTag} and the generated block rebuilt from {@code resolved}, in order.
   * When {@code targetTag} matches the current tag, the tag line is preserved byte for byte.
   * <p>
   * The result is parsed again before it is returned. A result that does not read back with {@code targetTag} and the same block fails with
   * {@link VersionPropertiesException}, so callers never write a file that the next run would reject.
   */
  public String render(String targetTag, ResolvedVersions resolved) {
    var candidate = renderUnchecked(targetTag, resolved);
    var reparsed = parse(candidate);
    var isConsistent = reparsed.tag().equals(targetTag) && reparsed.renderUnchecked(targetTag, resolved).equals(candidate) && reparsed.valueDifferences(resolved).isEmpty();

    if (!isConsistent) {
      throw new VersionPropertiesException("The updated properties file does not read back with %s=%s and the expected generated block".formatted(TAG_KEY, targetTag));
    }

    return candidate;
  }

  /**
   * Describes every way the generated block differs from what {@link #render(ResolvedVersions)} would write: missing, stale and untracked entries, and, when the
   * values all match, a block that is out of tracked-list order or was edited by hand. An empty list means a refresh would not change the file.
   */
  public List<String> differences(ResolvedVersions resolved) {
    var found = Stream.concat(
        valueDifferences(resolved).stream(), untrackedProperties(resolved).stream()
            .map("unexpected %s (no longer tracked)"::formatted))
        .toList();

    return (found.isEmpty() && !renderUnchecked(this.tag, resolved).equals(this.content)) ? List.of("the generated block is not in tracked-list order or was edited by hand") :
        found;
  }

  /**
   * Lists, as {@code key=value}, the entries of the generated block that are not derived from {@code resolved}. A refresh removes them.
   */
  public List<String> untrackedProperties(ResolvedVersions resolved) {
    var expectedKeys = resolved.properties()
        .stream()
        .map(GeneratedProperty::name)
        .collect(Collectors.toUnmodifiableSet());
    var generated = load(this.block.content(this.content));

    return generated.stringPropertyNames()
        .stream()
        .filter(key -> !expectedKeys.contains(key))
        .sorted()
        .map(key -> "%s=%s".formatted(key, generated.getProperty(key)))
        .toList();
  }

  private List<String> valueDifferences(ResolvedVersions resolved) {
    var generated = load(this.block.content(this.content));

    return resolved.properties()
        .stream()
        .map(property -> describeDifference(property, generated.getProperty(property.name())))
        .flatMap(Optional::stream)
        .toList();
  }

  private static Optional<String> describeDifference(GeneratedProperty expected, @Nullable String actual) {
    return Optional.ofNullable(actual)
        .map(value -> value.equals(expected.value()) ? Optional.<String>empty() : Optional.of("stale %s=%s, expected %s".formatted(expected.name(), value, expected.value())))
        .orElseGet(() -> Optional.of("missing %s=%s".formatted(expected.name(), expected.value())));
  }

  private String renderUnchecked(String targetTag, ResolvedVersions resolved) {
    if ((targetTag == null) || !TAG.matcher(targetTag).matches()) {
      throw new VersionPropertiesException("'%s' is not a valid value for %s".formatted(targetTag, TAG_KEY));
    }

    var generated = Stream.concat(
        Stream.of(BLOCK_NOTICE), resolved.properties()
            .stream()
            .map(property -> "%s=%s".formatted(property.name(), property.value())))
        .map(line -> line + this.block.newline())
        .collect(Collectors.joining());
    var rendered = String.join("", this.content.substring(0, this.block.contentStart()), generated, this.content.substring(this.block.contentEnd()));

    return this.tag.equals(targetTag) ? rendered : TAG_LINE.matcher(rendered).replaceFirst(match -> Matcher.quoteReplacement(match.group(1) + targetTag));
  }

  private static void requireSingleLineTag(String content) {
    var tagLines = TAG_LINE.matcher(content)
        .results()
        .toList();
    var isRewritable = (tagLines.size() == 1) && !endsWithContinuation(tagLines.getFirst().group(2));

    if (!isRewritable) {
      throw new VersionPropertiesException("'%1$s' must be written on a single line as %1$s=<tag>".formatted(TAG_KEY));
    }
  }

  private void requireManagedKeysOutsideTheBlock() {
    var outside = load(this.block.outside(this.content));

    Stream.of(TAG_KEY, TRACKED_PACKAGES_KEY)
        .filter(key -> !outside.containsKey(key))
        .findFirst()
        .ifPresent(key -> {
          throw new VersionPropertiesException("'%s' must be defined outside the generated block".formatted(key));
        });

    RESERVED_PROPERTIES.stream()
        .sorted()
        .filter(outside::containsKey)
        .findFirst()
        .ifPresent(key -> {
          throw new VersionPropertiesException("'%s' is generated, so it must be defined inside the generated block only. Remove the hand-set line, then run the refresh task."
              .formatted(key));
        });

    this.trackedPackages.stream()
        .filter(trackedPackage -> outside.containsKey(trackedPackage.propertyName()))
        .findFirst()
        .ifPresent(trackedPackage -> {
          throw new VersionPropertiesException(
              "'%s', derived from tracked package '%s', is already defined outside the generated block. Rename or remove that property."
                  .formatted(trackedPackage.propertyName(), trackedPackage.name()));
        });

    this.trackedPackages.stream()
        .filter(trackedPackage -> RESERVED_PROPERTIES.contains(trackedPackage.propertyName()))
        .findFirst()
        .ifPresent(trackedPackage -> {
          throw new VersionPropertiesException(
              "'%s', derived from tracked package '%s', is a Python version property of the generated block. Track a package with another name."
                  .formatted(trackedPackage.propertyName(), trackedPackage.name()));
        });
  }

  private static boolean endsWithContinuation(String line) {
    var matcher = TRAILING_BACKSLASHES.matcher(line);

    return matcher.find() && ((matcher.group().length() % 2) == 1);
  }

  private static Pattern markerLine(String word) {
    return Pattern.compile("^[ \\t\\f]*#[ \\t\\f]*%s generated Docling Serve versions[ \\t\\f]*$".formatted(word), Pattern.MULTILINE);
  }

  private static Properties loadRejectingDuplicates(String content) {
    var properties = new Properties() {
      @Override
      public synchronized Object put(Object key, Object value) {
        var previous = super.put(key, value);

        if (previous != null) {
          throw new VersionPropertiesException("Property '%s' is defined more than once in the properties file".formatted(key));
        }

        return previous;
      }
    };

    return load(properties, content);
  }

  private static Properties load(String content) {
    return load(new Properties(), content);
  }

  private static Properties load(Properties properties, String content) {
    try {
      properties.load(new StringReader(content));
    }
    catch (IOException | IllegalArgumentException e) {
      // Properties.load reports a malformed Unicode escape with an IllegalArgumentException
      throw new VersionPropertiesException("Failed to load properties: %s".formatted(e.getMessage()), e);
    }

    return properties;
  }

  private static Stream<String> parseList(String value) {
    return Arrays.stream(value.split(",", -1))
        .map(String::strip);
  }

  /**
   * The generated block's position: its content runs from just after the {@code BEGIN} line to the start of the {@code END} line.
   */
  private record Block(
      int contentStart,
      int contentEnd,
      String newline) {
    static Block locate(String content) {
      var begins = BLOCK_BEGIN_LINE.matcher(content)
          .results()
          .toList();
      var ends = BLOCK_END_LINE.matcher(content)
          .results()
          .toList();
      var isWellFormed = (begins.size() == 1) && (ends.size() == 1) && (begins.getFirst().end() < ends.getFirst().start());

      if (!isWellFormed) {
        throw new VersionPropertiesException("""
            Expected exactly one '%s' line followed by exactly one '%s' line in the properties file (found %d and %d). \
            Restore both marker lines around the generated versions, then run the refresh task.""".formatted(BLOCK_BEGIN, BLOCK_END, begins.size(), ends.size()));
      }

      var beginLineEnd = begins.getFirst().end();
      var newline = Stream.of("\r\n", "\n", "\r")
          .filter(terminator -> content.startsWith(terminator, beginLineEnd))
          .findFirst()
          .orElse("\n");

      return new Block(beginLineEnd + newline.length(), ends.getFirst().start(), newline);
    }

    String content(String fileContent) {
      return fileContent.substring(this.contentStart, this.contentEnd);
    }

    String outside(String fileContent) {
      return String.join("", fileContent.substring(0, this.contentStart), fileContent.substring(this.contentEnd));
    }
  }
}
