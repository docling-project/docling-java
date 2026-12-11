package ai.docling.client.tester.versions.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ai.docling.client.tester.versions.VersionFixtures;
import ai.docling.client.tester.versions.client.RepositoryFileUnavailableException;
import ai.docling.client.tester.versions.command.DoclingServeVersionsCommand.Operation;
import ai.docling.client.tester.versions.domain.LockedPackageNotFoundException;
import ai.docling.client.tester.versions.domain.VersionMetadataExitCodes;
import ai.docling.client.tester.versions.service.DoclingServeVersionsService;
import ai.docling.client.tester.versions.service.DoclingServeVersionsService.RefreshResult;
import ai.docling.client.tester.versions.service.DoclingServeVersionsService.VerificationResult;

class DoclingServeVersionsCommandTests {
  private static final Path FILE = Path.of("gradle.properties");

  DoclingServeVersionsService service;
  DoclingServeVersionsCommand command;

  @BeforeEach
  void setUp() {
    this.service = mock(DoclingServeVersionsService.class);
    this.command = new DoclingServeVersionsCommand(this.service);
    this.command.propertiesFile = FILE;
    this.command.uvVersion.uvVersion = VersionFixtures.UV;
  }

  @Test
  void refreshExitsWithZero() {
    this.command.operation = Operation.REFRESH;
    when(this.service.refresh(FILE, VersionFixtures.UV)).thenReturn(new RefreshResult("v1.41.0", VersionFixtures.resolve(VersionFixtures
        .lockfile(), VersionFixtures.BASELINE_PACKAGES), true));

    assertThat(this.command.call())
        .isEqualTo(VersionMetadataExitCodes.OK);
  }

  @Test
  void verifyExitsWithZeroWhenCurrent() {
    this.command.operation = Operation.VERIFY;
    when(this.service.verify(FILE, VersionFixtures.UV)).thenReturn(new VerificationResult("v1.41.0", List.of()));

    assertThat(this.command.call())
        .isEqualTo(VersionMetadataExitCodes.OK);
  }

  @Test
  void verifyExitsWithDriftWhenTheFileIsStale() {
    this.command.operation = Operation.VERIFY;
    when(this.service.verify(FILE, VersionFixtures.UV)).thenReturn(new VerificationResult("v1.41.0", List.of("stale wcwidthVersion=0.9.4, expected 0.9.5")));

    assertThat(this.command.call())
        .isEqualTo(VersionMetadataExitCodes.DRIFT);
  }

  @Test
  void validationAndLookupFailuresExitWithFailed() {
    this.command.operation = Operation.REFRESH;
    when(this.service.refresh(FILE, VersionFixtures.UV)).thenThrow(new LockedPackageNotFoundException("no-such-package", "v1.41.0"));

    assertThat(this.command.call())
        .isEqualTo(VersionMetadataExitCodes.FAILED);
  }

  @Test
  void anUnavailableLockfileExitsWithItsOwnCode() {
    this.command.operation = Operation.VERIFY;
    when(this.service.verify(FILE, VersionFixtures.UV)).thenThrow(new RepositoryFileUnavailableException("v1.41.0", "uv.lock", "HTTP 503", null));

    assertThat(this.command.call())
        .isEqualTo(VersionMetadataExitCodes.UNAVAILABLE);
  }
}
