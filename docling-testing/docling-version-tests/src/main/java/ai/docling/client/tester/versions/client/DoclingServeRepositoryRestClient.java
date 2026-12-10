package ai.docling.client.tester.versions.client;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

@Path("/docling-project/docling-serve")
@RegisterRestClient(configKey = "docling-serve-repository")
interface DoclingServeRepositoryRestClient {
  /**
   * Reads one file at the root of the repository at a tag. {@link DoclingServeRepositoryClient} maps the status.
   */
  @GET
  @Path("/{tag}/{file}")
  @Produces(MediaType.TEXT_PLAIN)
  Response fetchFile(@PathParam("tag") String tag, @PathParam("file") String file);
}
