package ai.docling.client.tester.versions.client;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;

import io.quarkus.test.junit.QuarkusTest;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;

@QuarkusTest
@ConnectWireMock
class DoclingServeRepositoryClientTests {
  private static final String LOCKFILE = "version = 1\n";

  @Inject
  DoclingServeRepositoryClient client;

  WireMock wireMock;

  private final List<StubMapping> stubs = new ArrayList<>();

  @BeforeEach
  void resetRequests() {
    this.wireMock.resetRequests();
  }

  @AfterEach
  void removeStubs() {
    this.stubs.forEach(this.wireMock::removeStubMapping);
    this.stubs.clear();
  }

  private static String path(String tag) {
    return "/docling-project/docling-serve/%s/uv.lock".formatted(tag);
  }

  private void stub(String tag, String scenario, String state, String nextState, int status) {
    var mapping = get(urlPathEqualTo(path(tag)))
        .inScenario(scenario)
        .whenScenarioStateIs(state)
        .willSetStateTo(nextState)
        .willReturn(aResponse().withStatus(status).withBody((status == 200) ? LOCKFILE : ""));

    this.stubs.add(this.wireMock.register(mapping));
  }

  private void verifyRequests(int count, String tag) {
    this.wireMock.verify(count, getRequestedFor(urlPathEqualTo(path(tag))));
  }

  @Test
  void fetchesTheLockfileOfATag() {
    var tag = "v-fetches";
    stub(tag, "fetches", Scenario.STARTED, Scenario.STARTED, 200);

    assertThat(this.client.fetchLockfile(tag))
        .isEqualTo(LOCKFILE);

    verifyRequests(1, tag);
  }

  @Test
  void succeedsAfterTwoTransientFailures() {
    var tag = "v-transient";
    stub(tag, "transient", Scenario.STARTED, "second", 503);
    stub(tag, "transient", "second", "third", 503);
    stub(tag, "transient", "third", "third", 200);

    assertThat(this.client.fetchLockfile(tag))
        .isEqualTo(LOCKFILE);

    verifyRequests(3, tag);
  }

  @Test
  void failsAfterTheConfiguredAttemptsForAPersistentFailure() {
    var tag = "v-persistent";
    stub(tag, "persistent", Scenario.STARTED, Scenario.STARTED, 503);

    assertThatThrownBy(() -> this.client.fetchLockfile(tag))
        .isInstanceOf(RepositoryFileUnavailableException.class)
        .hasMessageContaining(tag)
        .hasMessageContaining("HTTP 503");

    // One initial attempt and the three retries.
    verifyRequests(4, tag);
  }

  @Test
  void doesNotRetryANotFound() {
    var tag = "v-not-found";
    stub(tag, "not-found", Scenario.STARTED, Scenario.STARTED, 404);

    assertThatThrownBy(() -> this.client.fetchLockfile(tag))
        .isInstanceOf(RepositoryFileRejectedException.class)
        .hasMessage("Could not read uv.lock for tag v-not-found: HTTP 404");

    verifyRequests(1, tag);
  }

  @Test
  void doesNotRetryOtherClientErrors() {
    var tag = "v-forbidden";
    stub(tag, "forbidden", Scenario.STARTED, Scenario.STARTED, 403);

    assertThatThrownBy(() -> this.client.fetchLockfile(tag))
        .isInstanceOf(RepositoryFileRejectedException.class)
        .hasMessageContaining("HTTP 403");

    verifyRequests(1, tag);
  }

  @Test
  void retriesATooManyRequestsResponse() {
    var tag = "v-throttled";
    stub(tag, "throttled", Scenario.STARTED, "second", 429);
    stub(tag, "throttled", "second", "second", 200);

    assertThat(this.client.fetchLockfile(tag))
        .isEqualTo(LOCKFILE);

    verifyRequests(2, tag);
  }

  @Test
  void fetchesThePythonVersionOfATag() {
    var tag = "v-python";
    var mapping = get(urlPathEqualTo("/docling-project/docling-serve/%s/.python-version".formatted(tag)))
        .willReturn(aResponse().withStatus(200).withBody("3.12\n"));
    this.stubs.add(this.wireMock.register(mapping));

    assertThat(this.client.fetchPythonVersion(tag))
        .isEqualTo("3.12\n");
  }

  @Test
  void retriesATransientFailureWhileFetchingThePythonVersion() {
    var tag = "v-python-transient";
    var path = "/docling-project/docling-serve/%s/.python-version".formatted(tag);
    this.stubs.add(this.wireMock.register(get(urlPathEqualTo(path)).inScenario("python-transient")
        .whenScenarioStateIs(Scenario.STARTED)
        .willSetStateTo("second")
        .willReturn(aResponse().withStatus(503))));
    this.stubs.add(this.wireMock.register(get(urlPathEqualTo(path)).inScenario("python-transient")
        .whenScenarioStateIs("second")
        .willReturn(aResponse().withStatus(200).withBody("3.13"))));

    assertThat(this.client.fetchPythonVersion(tag))
        .isEqualTo("3.13");

    this.wireMock.verify(2, getRequestedFor(urlPathEqualTo(path)));
  }

  @Test
  void aMissingPythonVersionFileIsRejectedWithoutRetryAndNamesTheFile() {
    var tag = "v-python-missing";
    var path = "/docling-project/docling-serve/%s/.python-version".formatted(tag);
    this.stubs.add(this.wireMock.register(get(urlPathEqualTo(path)).willReturn(aResponse().withStatus(404))));

    assertThatThrownBy(() -> this.client.fetchPythonVersion(tag))
        .isInstanceOf(RepositoryFileRejectedException.class)
        .hasMessage("Could not read .python-version for tag v-python-missing: HTTP 404");

    this.wireMock.verify(1, getRequestedFor(urlPathEqualTo(path)));
  }

  @Test
  void aPersistentFailureWhileFetchingThePythonVersionNamesTheFile() {
    var tag = "v-python-persistent";
    var path = "/docling-project/docling-serve/%s/.python-version".formatted(tag);
    this.stubs.add(this.wireMock.register(get(urlPathEqualTo(path)).willReturn(aResponse().withStatus(503))));

    assertThatThrownBy(() -> this.client.fetchPythonVersion(tag))
        .isInstanceOf(RepositoryFileUnavailableException.class)
        .hasMessage("Could not read .python-version for tag v-python-persistent: HTTP 503");

    this.wireMock.verify(4, getRequestedFor(urlPathEqualTo(path)));
  }
}
