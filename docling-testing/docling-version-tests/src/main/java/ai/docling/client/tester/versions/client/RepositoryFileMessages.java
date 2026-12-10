package ai.docling.client.tester.versions.client;

import org.jspecify.annotations.Nullable;

/**
 * The message shared by the repository file exceptions.
 */
final class RepositoryFileMessages {
  private RepositoryFileMessages() {
  }

  static String describe(@Nullable String tag, @Nullable String path, String reason) {
    return (tag != null) ? "Could not read %s for tag %s: %s".formatted((path != null) ? path : "a file", tag, reason) : reason;
  }
}
