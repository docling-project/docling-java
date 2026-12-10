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
class UvRepositoryClientTests {
  private static final String FILE = "crates/uv-python-managed/download-metadata.json";

  @Inject
  UvRepositoryClient client;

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

  private static String path(String uvVersion) {
    return "/astral-sh/uv/%s/%s".formatted(uvVersion, FILE);
  }

  @Test
  void fetchesThePythonDownloadsOfAUvRelease() {
    this.stubs.add(this.wireMock.register(get(urlPathEqualTo(path("0.0.1"))).willReturn(aResponse().withStatus(200).withBody("{}"))));

    assertThat(this.client.fetchPythonDownloads("0.0.1"))
        .isEqualTo("{}");
  }

  @Test
  void retriesATransientFailure() {
    var path = path("0.0.2");
    this.stubs.add(this.wireMock.register(get(urlPathEqualTo(path)).inScenario("uv-transient")
        .whenScenarioStateIs(Scenario.STARTED)
        .willSetStateTo("second")
        .willReturn(aResponse().withStatus(503))));
    this.stubs.add(this.wireMock.register(get(urlPathEqualTo(path)).inScenario("uv-transient")
        .whenScenarioStateIs("second")
        .willReturn(aResponse().withStatus(200).withBody("{}"))));

    assertThat(this.client.fetchPythonDownloads("0.0.2"))
        .isEqualTo("{}");

    this.wireMock.verify(2, getRequestedFor(urlPathEqualTo(path)));
  }

  @Test
  void aMovedFileIsRejectedWithoutRetryAndNamesTheUvVersionAndFile() {
    var path = path("0.0.3");
    this.stubs.add(this.wireMock.register(get(urlPathEqualTo(path)).willReturn(aResponse().withStatus(404))));

    assertThatThrownBy(() -> this.client.fetchPythonDownloads("0.0.3"))
        .isInstanceOf(RepositoryFileRejectedException.class)
        .hasMessage("Could not read %s for tag 0.0.3: HTTP 404".formatted(FILE));

    this.wireMock.verify(1, getRequestedFor(urlPathEqualTo(path)));
  }

  @Test
  void aPersistentFailureIsReportedAsUnavailableAfterTheRetries() {
    var path = path("0.0.4");
    this.stubs.add(this.wireMock.register(get(urlPathEqualTo(path)).willReturn(aResponse().withStatus(503))));

    assertThatThrownBy(() -> this.client.fetchPythonDownloads("0.0.4"))
        .isInstanceOf(RepositoryFileUnavailableException.class)
        .hasMessageContaining(FILE);

    this.wireMock.verify(4, getRequestedFor(urlPathEqualTo(path)));
  }
}
