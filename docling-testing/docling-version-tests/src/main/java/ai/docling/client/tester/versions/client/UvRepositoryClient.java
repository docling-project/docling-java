package ai.docling.client.tester.versions.client;

import java.time.temporal.ChronoUnit;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.ProcessingException;

import org.eclipse.microprofile.faulttolerance.Retry;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.smallrye.faulttolerance.api.ExponentialBackoff;

/**
 * Reads the list of Python builds that a uv release can download from the uv repository. Only transient failures are retried.
 */
@ApplicationScoped
public class UvRepositoryClient {
  /** The file below the uv tag that uv embeds to know which Python builds it can download. Its location has changed between uv releases. */
  static final String PYTHON_DOWNLOADS_FILE = "crates/uv-python-managed/download-metadata.json";

  private final UvRepositoryRestClient restClient;

  protected UvRepositoryClient(@RestClient UvRepositoryRestClient restClient) {
    this.restClient = restClient;
  }

  /**
   * Reads the Python download metadata of a uv release.
   *
   * @param uvVersion the uv release, which is also its tag
   */
  @Retry(maxRetries = 3, delay = 250, delayUnit = ChronoUnit.MILLIS, jitter = 100, jitterDelayUnit = ChronoUnit.MILLIS, retryOn = RepositoryFileUnavailableException.class)
  @ExponentialBackoff
  public String fetchPythonDownloads(String uvVersion) {
    try {
      return this.restClient.fetchPythonDownloads(uvVersion);
    }
    catch (ProcessingException e) {
      throw new RepositoryFileUnavailableException(uvVersion, PYTHON_DOWNLOADS_FILE, e.getMessage(), e);
    }
  }
}
