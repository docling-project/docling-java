package ai.docling.client.tester.versions.client;

import java.time.temporal.ChronoUnit;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.ProcessingException;

import org.eclipse.microprofile.faulttolerance.Retry;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.smallrye.faulttolerance.api.ExponentialBackoff;

/**
 * Reads files of a Docling Serve release from its repository using the Jakarta REST client. Only transient failures are retried.
 */
@ApplicationScoped
public class DoclingServeRepositoryClient {
  static final String LOCKFILE = "uv.lock";
  static final String PYTHON_VERSION_FILE = ".python-version";

  private final DoclingServeRepositoryRestClient restClient;

  protected DoclingServeRepositoryClient(@RestClient DoclingServeRepositoryRestClient restClient) {
    this.restClient = restClient;
  }

  /**
   * Reads the {@code uv.lock} of a Docling Serve release.
   */
  @Retry(maxRetries = 3, delay = 250, delayUnit = ChronoUnit.MILLIS, jitter = 100, jitterDelayUnit = ChronoUnit.MILLIS, retryOn = RepositoryFileUnavailableException.class)
  @ExponentialBackoff
  public String fetchLockfile(String tag) {
    try {
      return this.restClient.fetchFile(tag, LOCKFILE);
    }
    catch (ProcessingException e) {
      throw new RepositoryFileUnavailableException(tag, LOCKFILE, e.getMessage(), e);
    }
  }

  /**
   * Reads the {@code .python-version} of a Docling Serve release.
   */
  @Retry(maxRetries = 3, delay = 250, delayUnit = ChronoUnit.MILLIS, jitter = 100, jitterDelayUnit = ChronoUnit.MILLIS, retryOn = RepositoryFileUnavailableException.class)
  @ExponentialBackoff
  public String fetchPythonVersion(String tag) {
    try {
      return this.restClient.fetchFile(tag, PYTHON_VERSION_FILE);
    }
    catch (ProcessingException e) {
      throw new RepositoryFileUnavailableException(tag, PYTHON_VERSION_FILE, e.getMessage(), e);
    }
  }
}
