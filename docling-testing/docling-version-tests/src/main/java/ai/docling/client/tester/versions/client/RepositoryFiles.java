package ai.docling.client.tester.versions.client;

import java.util.Optional;
import java.util.function.Supplier;

import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;

/**
 * Reads one file of an upstream repository and maps every failure to the exception that decides whether it is retried: I/O errors and HTTP 408,
 * 429 and 5xx are transient ({@link RepositoryFileUnavailableException}); any other status but 200 is not ({@link RepositoryFileRejectedException}).
 */
final class RepositoryFiles {
  private static final int TOO_MANY_REQUESTS = 429;

  private RepositoryFiles() {
  }

  static String read(String tag, String path, Supplier<Response> request) {
    try (var response = request.get()) {
      return Optional.of(response)
          .filter(ok -> ok.getStatus() == Status.OK.getStatusCode())
          .map(ok -> ok.readEntity(String.class))
          .orElseThrow(() -> forStatus(response.getStatus(), tag, path));
    }
    catch (WebApplicationException e) {
      // The default exception mapper of the REST client throws for HTTP 400 and above
      throw forStatus(e.getResponse().getStatus(), tag, path);
    }
    catch (ProcessingException e) {
      throw new RepositoryFileUnavailableException(tag, path, e.getMessage(), e);
    }
  }

  private static RuntimeException forStatus(int status, String tag, String path) {
    var isTransient = (status == Status.REQUEST_TIMEOUT.getStatusCode()) || (status == TOO_MANY_REQUESTS) || (status >= Status.INTERNAL_SERVER_ERROR.getStatusCode());

    return isTransient ? new RepositoryFileUnavailableException(tag, path, "HTTP %d".formatted(status), null) : new RepositoryFileRejectedException(tag, path, status);
  }
}
