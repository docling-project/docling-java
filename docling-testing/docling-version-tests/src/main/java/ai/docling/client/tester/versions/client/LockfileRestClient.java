package ai.docling.client.tester.versions.client;

import java.net.URI;
import java.util.Optional;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

import io.quarkus.rest.client.reactive.ClientExceptionMapper;

@Path("/docling-project/docling-serve")
@RegisterRestClient(configKey = "docling-serve-lockfile")
interface LockfileRestClient {
  int TOO_MANY_REQUESTS = 429;

  @GET
  @Path("/{tag}/uv.lock")
  @Produces(MediaType.TEXT_PLAIN)
  String fetchLockfile(@PathParam("tag") String tag);

  @ClientExceptionMapper
  static RuntimeException toException(Response response, URI uri) {
    var status = response.getStatus();
    var tag = extractTag(uri);

    if ((status == Status.REQUEST_TIMEOUT.getStatusCode()) || (status == TOO_MANY_REQUESTS) || (status >= Status.INTERNAL_SERVER_ERROR.getStatusCode())) {
      return new LockfileUnavailableException(tag, "HTTP %d".formatted(status), null);
    }
    else if (status != Status.OK.getStatusCode()) {
      return new LockfileRejectedException(tag, status);
    }

    return null;
  }

  private static String extractTag(URI uri) {
    return Optional.ofNullable(uri)
        .map(URI::getPath)
        .map(path -> path.split("/"))
        .filter(segments -> segments.length >= 2)
        .map(segments -> segments[segments.length - 2])
        .orElse(null);
  }
}
