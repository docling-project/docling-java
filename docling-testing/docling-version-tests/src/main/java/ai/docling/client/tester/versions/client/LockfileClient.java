package ai.docling.client.tester.versions.client;

import java.time.temporal.ChronoUnit;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.ProcessingException;

import org.eclipse.microprofile.faulttolerance.Retry;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.smallrye.faulttolerance.api.ExponentialBackoff;

@ApplicationScoped
public class LockfileClient {
  private final LockfileRestClient restClient;

  protected LockfileClient(@RestClient LockfileRestClient restClient) {
    this.restClient = restClient;
  }

  /**
   * Reads the {@code uv.lock} of a Docling Serve release using the Jakarta REST client. Only transient failures are retried.
   */
  @Retry(maxRetries = 3, delay = 250, delayUnit = ChronoUnit.MILLIS, jitter = 100, jitterDelayUnit = ChronoUnit.MILLIS, retryOn = LockfileUnavailableException.class)
  @ExponentialBackoff
  public String fetchLockfile(String tag) {
    try {
      return this.restClient.fetchLockfile(tag);
    }
    catch (ProcessingException e) {
      throw new LockfileUnavailableException(tag, e.getMessage(), e);
    }
  }
}
