package ai.docling.client.tester.versions.service;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import ai.docling.client.tester.versions.domain.ResolvedVersions;
import ai.docling.client.tester.versions.domain.UvVersion;
import ai.docling.client.tester.versions.domain.VersionProperties;
import ai.docling.client.tester.versions.domain.VersionPropertiesException;

import io.quarkus.logging.Log;

/**
 * Refreshes and verifies the generated Docling Serve versions in the root properties file. Both operations look the versions up on every call: the
 * package versions in the upstream {@code uv.lock} of the file's current tag, and the Python versions in its {@code .python-version} and the Python
 * downloads of the given uv release.
 */
@ApplicationScoped
public class DoclingServeVersionsService {
  // Properties files are ISO-8859-1, which also guarantees a lossless round trip of every byte outside the generated block and the tag line.
  private static final Charset CHARSET = StandardCharsets.ISO_8859_1;

  private final PackageVersionResolver packageResolver;
  private final PythonVersionResolver pythonResolver;

  DoclingServeVersionsService(PackageVersionResolver packageResolver, PythonVersionResolver pythonResolver) {
    this.packageResolver = packageResolver;
    this.pythonResolver = pythonResolver;
  }

  /**
   * Rebuilds the generated block for the file's current tag, in tracked-list order, and removes entries for packages that are no longer tracked.
   * The file is replaced atomically and only when its content changes. Nothing is written when validation or the lookup fails.
   */
  public RefreshResult refresh(Path propertiesFile, UvVersion uvVersion) {
    var path = propertiesFile.toAbsolutePath();
    var original = read(path);
    var properties = VersionProperties.parse(original);
    var resolved = resolve(properties.tag(), properties, uvVersion);
    var candidate = properties.render(resolved);
    var isChanged = !candidate.equals(original);

    logRemovedProperties(properties, resolved);

    if (isChanged) {
      writeAtomically(path, candidate);
      Log.infof("Updated the generated Docling Serve versions in %s for tag %s", path, properties.tag());
    }
    else {
      Log.infof("The generated Docling Serve versions in %s are already current for tag %s", path, properties.tag());
    }

    return new RefreshResult(properties.tag(), resolved, isChanged);
  }

  /**
   * Compares the generated block with what a refresh would write for the file's current tag: missing, stale and untracked entries, and the block's
   * order. Never writes.
   */
  public VerificationResult verify(Path propertiesFile, UvVersion uvVersion) {
    var properties = VersionProperties.parse(read(propertiesFile.toAbsolutePath()));
    var differences = properties.differences(resolve(properties.tag(), properties, uvVersion));

    return new VerificationResult(properties.tag(), differences);
  }

  LoadedVersionProperties load(Path propertiesFile) {
    var path = propertiesFile.toAbsolutePath();
    var original = read(path);
    var properties = VersionProperties.parse(original);

    return new LoadedVersionProperties(path, original, properties);
  }

  ReconcileResult reconcile(LoadedVersionProperties loaded, String targetTag, boolean dryRun, UvVersion uvVersion) {
    var properties = loaded.properties();
    var resolved = resolve(targetTag, properties, uvVersion);
    var differences = properties.differences(resolved);
    var candidate = properties.render(targetTag, resolved);
    var isChanged = !candidate.equals(loaded.originalContent());
    var isTagChanged = !targetTag.equals(properties.tag());

    logRemovedProperties(properties, resolved);

    if (isChanged && !dryRun) {
      writeAtomically(loaded.path(), candidate);
    }

    return new ReconcileResult(properties.tag(), targetTag, resolved, differences, isChanged, isTagChanged, dryRun);
  }

  private ResolvedVersions resolve(String tag, VersionProperties properties, UvVersion uvVersion) {
    return new ResolvedVersions(this.pythonResolver.resolve(tag, uvVersion), this.packageResolver.resolve(tag, properties.trackedPackages()));
  }

  private static void logRemovedProperties(VersionProperties properties, ResolvedVersions resolved) {
    for (var removed : properties.untrackedProperties(resolved)) {
      Log.infof("%s is no longer tracked, so it is dropped from the generated block", removed);
    }
  }

  private static String read(Path path) {
    try {
      return Files.readString(path, CHARSET);
    }
    catch (IOException e) {
      throw new VersionPropertiesException("Could not read %s: %s".formatted(path, e), e);
    }
  }

  private static void writeAtomically(Path path, String content) {
    try {
      var temporary = Files.createTempFile(path.getParent(), ".docling-serve-versions-", ".tmp");

      try {
        Files.writeString(temporary, content, CHARSET);
        copyPermissions(path, temporary);
        Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      }
      catch (IOException | RuntimeException e) {
        Files.deleteIfExists(temporary);
        throw e;
      }
    }
    catch (IOException e) {
      throw new VersionPropertiesException("Could not write %s: %s".formatted(path, e), e);
    }
  }

  private static void copyPermissions(Path from, Path to) throws IOException {
    try {
      Files.setPosixFilePermissions(to, Files.getPosixFilePermissions(from));
    }
    catch (UnsupportedOperationException e) {
      Log.debugf("POSIX file permissions are not supported for %s", from);
    }
  }

  public record RefreshResult(
      String tag,
      ResolvedVersions versions,
      boolean isChanged) {
  }

  public record VerificationResult(
      String tag,
      List<String> differences) {
    public boolean isCurrent() {
      return this.differences.isEmpty();
    }
  }

  record LoadedVersionProperties(
      Path path,
      String originalContent,
      VersionProperties properties) {
  }

  record ReconcileResult(
      String currentTag,
      String selectedTag,
      ResolvedVersions versions,
      List<String> packageDifferences,
      boolean isChanged,
      boolean isTagChanged,
      boolean isDryRun) {
  }
}
