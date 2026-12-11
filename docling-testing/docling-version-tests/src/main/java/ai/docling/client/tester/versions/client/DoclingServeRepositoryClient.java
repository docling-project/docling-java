package ai.docling.client.tester.versions.client;

import java.time.temporal.ChronoUnit;

import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.faulttolerance.Retry;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.smallrye.faulttolerance.api.ExponentialBackoff;

/**
 * Reads files of a Docling Serve release from its repository using the Jakarta REST client. Only transient failures are retried, with the same
 * policy for every file.
 */
@ApplicationScoped
@Retry(maxRetries = 3, delay = 250, delayUnit = ChronoUnit.MILLIS, jitter = 100, jitterDelayUnit = ChronoUnit.MILLIS, retryOn = RepositoryFileUnavailableException.class)
@ExponentialBackoff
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
  public String fetchLockfile(String tag) {
    return fetchFile(tag, LOCKFILE);
  }

  /**
   * Reads the {@code .python-version} of a Docling Serve release.
   */
  public String fetchPythonVersion(String tag) {
    return fetchFile(tag, PYTHON_VERSION_FILE);
  }

  private String fetchFile(String tag, String file) {
    return RepositoryFiles.read(tag, file, () -> this.restClient.fetchFile(tag, file));
  }
}
