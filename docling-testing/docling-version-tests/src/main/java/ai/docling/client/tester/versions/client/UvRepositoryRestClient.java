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

@Path("/astral-sh/uv")
@RegisterRestClient(configKey = "uv-repository")
interface UvRepositoryRestClient {
  @GET
  @Path("/{tag}/" + UvRepositoryClient.PYTHON_DOWNLOADS_FILE)
  @Produces(MediaType.TEXT_PLAIN)
  String fetchPythonDownloads(@PathParam("tag") String tag);

  @ClientExceptionMapper
  static RuntimeException toException(Response response, URI uri) {
    return RepositoryFileErrors.toException(response, uri, UvRepositoryClient.PYTHON_DOWNLOADS_FILE.split("/").length);
  }
}
