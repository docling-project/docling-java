package ai.docling.client.tester.versions;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import ai.docling.client.tester.versions.domain.LockedPackages;
import ai.docling.client.tester.versions.domain.ResolvedPackage;
import ai.docling.client.tester.versions.domain.TrackedPackage;

public final class VersionFixtures {
  public static final String TAG = "v1.41.0";
  public static final List<String> BASELINE_PACKAGES = List.of("docling-slim", "docling-core", "tabulate", "wcwidth");
  static final String PYDANTIC = """

      [[package]]
      name = "pydantic"
      version = "2.14.4"
      source = { registry = "https://pypi.org/simple" }
      """;

  private static final Path DIRECTORY = Path.of("src", "test", "resources", "docling-serve-versions");

  private VersionFixtures() {
  }

  public static String lockfile() {
    return read("uv-v1.41.0-excerpt.lock");
  }

  public static String lockfileWithPydantic() {
    return lockfile() + PYDANTIC;
  }

  public static String expectedProperties() {
    return read("sample-expected.properties");
  }

  public static String staleProperties() {
    return read("sample-stale.properties");
  }

  public static List<ResolvedPackage> resolve(String lockfile, List<String> packages) {
    return LockedPackages.parse(TAG, lockfile)
        .resolve(TrackedPackage.listOf(packages));
  }

  public static String withCrLf(String content) {
    return content.replace("\n", "\r\n");
  }

  private static String read(String fileName) {
    try {
      return Files.readString(DIRECTORY.resolve(fileName), StandardCharsets.ISO_8859_1);
    }
    catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
