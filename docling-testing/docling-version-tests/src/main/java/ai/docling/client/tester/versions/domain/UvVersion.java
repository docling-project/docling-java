package ai.docling.client.tester.versions.domain;

import java.util.regex.Pattern;

/**
 * A uv release such as {@code 0.13.13}, which is also the name of its git tag. It is validated because it becomes part of the URL that the Python
 * download metadata is read from.
 *
 * @param value the {@code major.minor.patch} version
 */
public record UvVersion(
    String value) {
  private static final Pattern VERSION = Pattern.compile("\\d+\\.\\d+\\.\\d+");

  public UvVersion {
    if ((value == null) || !VERSION.matcher(value).matches()) {
      throw new IllegalArgumentException("'%s' is not a uv release version. Expected major.minor.patch, such as 0.13.13.".formatted(value));
    }
  }

  @Override
  public String toString() {
    return this.value;
  }
}
