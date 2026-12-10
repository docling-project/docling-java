package ai.docling.client.tester.versions.client;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

@Path("/astral-sh/uv")
@RegisterRestClient(configKey = "uv-repository")
interface UvRepositoryRestClient {
  /**
   * Reads the Python download metadata at a uv tag. {@link UvRepositoryClient} maps the status.
   */
  @GET
  @Path("/{tag}/" + UvRepositoryClient.PYTHON_DOWNLOADS_FILE)
  @Produces(MediaType.TEXT_PLAIN)
  Response fetchPythonDownloads(@PathParam("tag") String tag);
}
