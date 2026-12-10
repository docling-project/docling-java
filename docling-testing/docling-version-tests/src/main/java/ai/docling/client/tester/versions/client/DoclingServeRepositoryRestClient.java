package ai.docling.client.tester.versions.client;

import java.net.URI;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

import io.quarkus.rest.client.reactive.ClientExceptionMapper;

@Path("/docling-project/docling-serve")
@RegisterRestClient(configKey = "docling-serve-repository")
interface DoclingServeRepositoryRestClient {
  /**
   * Reads one file at the root of the repository at a tag.
   *
   * @param file a file name, not a nested path, so that {@link RepositoryFileErrors} finds the tag and file in the request URI
   */
  @GET
  @Path("/{tag}/{file}")
  @Produces(MediaType.TEXT_PLAIN)
  String fetchFile(@PathParam("tag") String tag, @PathParam("file") String file);

  @ClientExceptionMapper
  static RuntimeException toException(Response response, URI uri) {
    return RepositoryFileErrors.toException(response, uri);
  }
}
