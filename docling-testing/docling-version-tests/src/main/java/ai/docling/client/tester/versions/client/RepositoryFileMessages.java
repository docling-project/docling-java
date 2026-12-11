package ai.docling.client.tester.versions.client;

/**
 * The message shared by the repository file exceptions.
 */
final class RepositoryFileMessages {
  private RepositoryFileMessages() {
  }

  static String describe(String tag, String path, String reason) {
    return "Could not read %s for tag %s: %s".formatted(path, tag, reason);
  }
}
