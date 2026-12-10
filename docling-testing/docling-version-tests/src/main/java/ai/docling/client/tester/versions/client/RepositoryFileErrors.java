package ai.docling.client.tester.versions.client;

import java.net.URI;
import java.util.Arrays;
import java.util.Optional;

import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;

import org.jspecify.annotations.Nullable;

/**
 * Maps the HTTP status of a repository file fetch to the exception that decides whether it is retried.
 */
final class RepositoryFileErrors {
  private static final int TOO_MANY_REQUESTS = 429;

  private RepositoryFileErrors() {
  }

  @Nullable
  static RuntimeException toException(Response response, @Nullable URI uri) {
    return toException(response, uri, 1);
  }

  /**
   * @param pathSegments the number of path segments of the file below the tag, so the tag and file are found in the request URI
   */
  @Nullable
  static RuntimeException toException(Response response, @Nullable URI uri, int pathSegments) {
    var status = response.getStatus();
    var segments = segmentsOf(uri);
    var tag = (segments.length > pathSegments) ? segments[segments.length - pathSegments - 1] : null;
    var path = (segments.length >= pathSegments) ? String.join("/", Arrays.copyOfRange(segments, segments.length - pathSegments, segments.length)) : null;

    if ((status == Status.REQUEST_TIMEOUT.getStatusCode()) || (status == TOO_MANY_REQUESTS) || (status >= Status.INTERNAL_SERVER_ERROR.getStatusCode())) {
      return new RepositoryFileUnavailableException(tag, path, "HTTP %d".formatted(status), null);
    }
    else if (status != Status.OK.getStatusCode()) {
      return new RepositoryFileRejectedException(tag, path, status);
    }

    return null;
  }

  private static String[] segmentsOf(@Nullable URI uri) {
    return Optional.ofNullable(uri)
        .map(URI::getPath)
        .map(path -> Arrays.stream(path.split("/"))
            .filter(segment -> !segment.isEmpty())
            .toArray(String[]::new))
        .orElseGet(() -> new String[0]);
  }
}
