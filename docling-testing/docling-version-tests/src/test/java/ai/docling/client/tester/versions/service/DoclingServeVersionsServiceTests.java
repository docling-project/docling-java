package ai.docling.client.tester.versions.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ai.docling.client.tester.versions.VersionFixtures;
import ai.docling.client.tester.versions.client.DoclingServeRepositoryClient;
import ai.docling.client.tester.versions.client.RepositoryFileUnavailableException;
import ai.docling.client.tester.versions.domain.AmbiguousLockedVersionException;
import ai.docling.client.tester.versions.domain.LockedPackageNotFoundException;
import ai.docling.client.tester.versions.domain.MalformedLockfileException;
import ai.docling.client.tester.versions.domain.MalformedPythonVersionException;
import ai.docling.client.tester.versions.domain.PythonVersionNotDownloadableException;
import ai.docling.client.tester.versions.domain.VersionPropertiesException;
import ai.docling.client.tester.versions.service.DoclingServeVersionsService.RefreshResult;

class DoclingServeVersionsServiceTests {
  private static final String LIST_LINE = "doclingServeTrackedPackages=docling-slim,docling-core,tabulate,wcwidth";

  @TempDir
  Path directory;

  VersionResolvers resolvers;
  DoclingServeRepositoryClient repositoryClient;
  DoclingServeVersionsService service;
  Path file;

  @BeforeEach
  void setUp() {
    this.resolvers = new VersionResolvers();
    this.repositoryClient = this.resolvers.repositoryClient;
    this.service = this.resolvers.service();
    this.file = this.directory.resolve("gradle.properties");
  }

  private void givenFile(String content) throws IOException {
    Files.writeString(this.file, content, StandardCharsets.ISO_8859_1);
  }

  private void givenTrackedList(String list) throws IOException {
    givenFile(content().replaceAll("(?m)^doclingServeTrackedPackages=.*$", "doclingServeTrackedPackages=" + list));
  }

  private void givenLockfile(String lockfile) {
    when(this.repositoryClient.fetchLockfile(VersionFixtures.TAG)).thenReturn(lockfile);
  }

  private String content() throws IOException {
    return Files.readString(this.file, StandardCharsets.ISO_8859_1);
  }

  @Nested
  class Refresh {
    @Test
    void restoresTheStaleBlockOnTheSameTag() throws IOException {
      givenFile(VersionFixtures.staleProperties());
      givenLockfile(VersionFixtures.lockfile());

      assertThat(service.refresh(file, VersionFixtures.UV))
          .extracting(RefreshResult::tag, RefreshResult::isChanged)
          .containsExactly("v1.41.0", true);

      assertThat(content())
          .isEqualTo(VersionFixtures.expectedProperties());
    }

    @Test
    void aSecondIdenticalRefreshLeavesTheFileUntouched() throws IOException {
      givenFile(VersionFixtures.staleProperties());
      givenLockfile(VersionFixtures.lockfile());
      service.refresh(file, VersionFixtures.UV);
      var afterFirst = Files.readAllBytes(file);
      var modifiedAfterFirst = Files.getLastModifiedTime(file);

      assertThat(service.refresh(file, VersionFixtures.UV).isChanged())
          .isFalse();

      assertThat(file)
          .hasBinaryContent(afterFirst);

      assertThat(Files.getLastModifiedTime(file))
          .isEqualTo(modifiedAfterFirst);

      verify(repositoryClient, times(2)).fetchLockfile(VersionFixtures.TAG);
    }

    @Test
    void addsTrackedPackagesOnTheSameTag() throws IOException {
      givenFile(VersionFixtures.expectedProperties());
      givenLockfile(VersionFixtures.lockfileWithPydantic());

      givenTrackedList("docling-slim,docling-core,tabulate,wcwidth,pydantic");
      service.refresh(file, VersionFixtures.UV);

      assertThat(content())
          .contains("""
              doclingSlimVersion=2.155.0
              doclingCoreVersion=2.108.0
              tabulateVersion=0.10.0
              wcwidthVersion=0.9.5
              pydanticVersion=2.14.4
              """)
          .contains("someOther=value");

      givenTrackedList("docling-slim,docling-core,tabulate,wcwidth");
      service.refresh(file, VersionFixtures.UV);

      assertThat(content())
          .isEqualTo(VersionFixtures.expectedProperties());
    }

    @Test
    void removesPackagesNoLongerTrackedOnTheSameTag() throws IOException {
      givenFile(VersionFixtures.expectedProperties());
      givenLockfile(VersionFixtures.lockfile());
      givenTrackedList("docling-slim,docling-core,tabulate");

      service.refresh(file, VersionFixtures.UV);

      assertThat(content())
          .doesNotContain("wcwidthVersion")
          .contains("""
              tabulateVersion=0.10.0
              # END generated Docling Serve versions
              """);
    }

    @Test
    void failsBeforeTheLookupWhenATrackedPropertyIsDefinedOutsideTheBlock() throws IOException {
      var original = "pydanticVersion=pinned-elsewhere\n" + VersionFixtures.expectedProperties().replace(LIST_LINE, LIST_LINE + ",pydantic");
      givenFile(original);

      assertThatThrownBy(() -> service.refresh(file, VersionFixtures.UV))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("pydanticVersion");

      assertThat(file)
          .hasBinaryContent(original.getBytes(StandardCharsets.ISO_8859_1));

      verify(repositoryClient, never()).fetchLockfile(VersionFixtures.TAG);
    }

    @Test
    void keepsTheFilePermissions() throws IOException {
      givenFile(VersionFixtures.staleProperties());
      givenLockfile(VersionFixtures.lockfile());
      Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));

      service.refresh(file, VersionFixtures.UV);

      assertThat(Files.getPosixFilePermissions(file))
          .isEqualTo(PosixFilePermissions.fromString("rw-r--r--"));

      assertThat(directory.toFile().list())
          .containsExactly("gradle.properties");
    }

    @Test
    void failsBeforeTheLookupAndWritesNothingForAnInvalidFile() throws IOException {
      var invalid = VersionFixtures.staleProperties() + "doclingServeTag=v2.0.0\n";
      givenFile(invalid);

      assertThatThrownBy(() -> service.refresh(file, VersionFixtures.UV))
          .isInstanceOf(VersionPropertiesException.class);

      assertThat(file)
          .hasBinaryContent(invalid.getBytes(StandardCharsets.ISO_8859_1));

      verify(repositoryClient, never()).fetchLockfile(VersionFixtures.TAG);
    }

    @Test
    void failsBeforeTheLookupForCollidingNames() throws IOException {
      var colliding = VersionFixtures.staleProperties().replace("tabulate,wcwidth", "foo-1,foo1");
      givenFile(colliding);

      assertThatThrownBy(() -> service.refresh(file, VersionFixtures.UV))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("foo1Version");

      assertThat(file)
          .hasBinaryContent(colliding.getBytes(StandardCharsets.ISO_8859_1));

      verify(repositoryClient, never()).fetchLockfile(VersionFixtures.TAG);
    }

    @Test
    void writesNothingWhenAPackageIsMissingFromTheLockfile() throws IOException {
      var original = VersionFixtures.staleProperties().replace(LIST_LINE, LIST_LINE + ",no-such-package");
      givenFile(original);
      givenLockfile(VersionFixtures.lockfile());

      assertThatThrownBy(() -> service.refresh(file, VersionFixtures.UV))
          .isInstanceOf(LockedPackageNotFoundException.class)
          .hasMessageContaining("no-such-package")
          .hasMessageContaining("v1.41.0");

      assertThat(file)
          .hasBinaryContent(original.getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void writesNothingWhenAPackageHasSeveralLockedVersions() throws IOException {
      var original = VersionFixtures.staleProperties().replace(LIST_LINE, LIST_LINE + ",accelerate");
      givenFile(original);
      givenLockfile(VersionFixtures.lockfile());

      assertThatThrownBy(() -> service.refresh(file, VersionFixtures.UV))
          .isInstanceOf(AmbiguousLockedVersionException.class)
          .hasMessageContaining("1.15.0, 1.16.0");

      assertThat(file)
          .hasBinaryContent(original.getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void writesNothingForAMalformedLockfile() throws IOException {
      givenFile(VersionFixtures.staleProperties());
      givenLockfile("[[package");

      assertThatThrownBy(() -> service.refresh(file, VersionFixtures.UV))
          .isInstanceOf(MalformedLockfileException.class);

      assertThat(file)
          .hasBinaryContent(VersionFixtures.staleProperties().getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void writesNothingWhenTheLockfileIsUnavailable() throws IOException {
      givenFile(VersionFixtures.staleProperties());
      when(repositoryClient.fetchLockfile(VersionFixtures.TAG)).thenThrow(new RepositoryFileUnavailableException(VersionFixtures.TAG, "uv.lock", "HTTP 503", null));

      assertThatThrownBy(() -> service.refresh(file, VersionFixtures.UV))
          .isInstanceOf(RepositoryFileUnavailableException.class);

      assertThat(file)
          .hasBinaryContent(VersionFixtures.staleProperties().getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void failsForAFileThatDoesNotExist() {
      assertThatThrownBy(() -> service.refresh(directory.resolve("missing.properties"), VersionFixtures.UV))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("Could not read");
    }
  }

  @Nested
  class Verify {
    @Test
    void succeedsOnTheCorrectedBaseline() throws IOException {
      givenFile(VersionFixtures.expectedProperties());
      givenLockfile(VersionFixtures.lockfile());

      assertThat(service.verify(file, VersionFixtures.UV))
          .satisfies(result -> assertThat(result.isCurrent()).isTrue());
    }

    @Test
    void rejectsStaleValuesWithoutWriting() throws IOException {
      givenFile(VersionFixtures.staleProperties());
      givenLockfile(VersionFixtures.lockfile());

      assertThat(service.verify(file, VersionFixtures.UV).differences())
          .containsExactly(
              "stale doclingServePythonVersion=3.11, expected 3.12", "stale pythonVersion=3.11.9, expected 3.12.16", "stale doclingSlimVersion=2.100.0, expected 2.155.0", "stale tabulateVersion=0.9.0, expected 0.10.0", "stale wcwidthVersion=0.9.4, expected 0.9.5"
          );

      assertThat(file)
          .hasBinaryContent(VersionFixtures.staleProperties().getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void rejectsPropertiesOfPackagesNoLongerTracked() throws IOException {
      givenFile(VersionFixtures.expectedProperties().replace(LIST_LINE, "doclingServeTrackedPackages=docling-slim,docling-core,tabulate"));
      givenLockfile(VersionFixtures.lockfile());

      assertThat(service.verify(file, VersionFixtures.UV).differences())
          .containsExactly("unexpected wcwidthVersion=0.9.5 (no longer tracked)");
    }

    @Test
    void rejectsMissingKeys() throws IOException {
      givenFile(VersionFixtures.expectedProperties().replace("wcwidthVersion=0.9.5\n", ""));
      givenLockfile(VersionFixtures.lockfile());

      assertThat(service.verify(file, VersionFixtures.UV).differences())
          .containsExactly("missing wcwidthVersion=0.9.5");
    }
  }

  @Nested
  class PythonVersions {
    @Test
    void refreshWritesTheMinorAndTheNewestPatchTheUvCanDownload() throws IOException {
      givenFile(VersionFixtures.expectedProperties().replace("pythonVersion=3.12.16", "pythonVersion=3.12.3")
          .replace("doclingServePythonVersion=3.12", "doclingServePythonVersion=3.11"));
      givenLockfile(VersionFixtures.lockfile());

      service.refresh(file, VersionFixtures.UV);

      assertThat(content())
          .isEqualTo(VersionFixtures.expectedProperties());
    }

    @Test
    void aSecondRefreshProducesNoDiff() throws IOException {
      givenFile(VersionFixtures.staleProperties());
      givenLockfile(VersionFixtures.lockfile());
      service.refresh(file, VersionFixtures.UV);

      assertThat(service.refresh(file, VersionFixtures.UV).isChanged())
          .isFalse();
    }

    @Test
    void verifyReportsAStalePatch() throws IOException {
      givenFile(VersionFixtures.expectedProperties().replace("pythonVersion=3.12.16", "pythonVersion=3.12.15"));
      givenLockfile(VersionFixtures.lockfile());

      assertThat(service.verify(file, VersionFixtures.UV).differences())
          .containsExactly("stale pythonVersion=3.12.15, expected 3.12.16");
    }

    @Test
    void verifyReportsAMissingPatchAndMinor() throws IOException {
      givenFile(VersionFixtures.expectedProperties().replace("doclingServePythonVersion=3.12\n", "").replace("pythonVersion=3.12.16\n", ""));
      givenLockfile(VersionFixtures.lockfile());

      assertThat(service.verify(file, VersionFixtures.UV).differences())
          .containsExactly("missing doclingServePythonVersion=3.12", "missing pythonVersion=3.12.16");
    }

    @Test
    void followsTheMinorOfTheTag() throws IOException {
      when(repositoryClient.fetchPythonVersion(VersionFixtures.TAG)).thenReturn("3.13\n");
      givenFile(VersionFixtures.expectedProperties());
      givenLockfile(VersionFixtures.lockfile());

      assertThat(service.verify(file, VersionFixtures.UV).differences())
          .containsExactly("stale doclingServePythonVersion=3.12, expected 3.13", "stale pythonVersion=3.12.16, expected 3.13.6");
    }

    @Test
    void failsClearlyWhenTheMinorHasNoPatchOnEveryPlatformAndWritesNothing() throws IOException {
      when(repositoryClient.fetchPythonVersion(VersionFixtures.TAG)).thenReturn("3.11\n");
      givenFile(VersionFixtures.staleProperties());
      givenLockfile(VersionFixtures.lockfile());

      assertThatThrownBy(() -> service.refresh(file, VersionFixtures.UV))
          .isInstanceOf(PythonVersionNotDownloadableException.class)
          .hasMessageContaining("uv 0.13.13")
          .hasMessageContaining("CPython 3.11");

      assertThat(file)
          .hasBinaryContent(VersionFixtures.staleProperties().getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void failsOnAMalformedPythonVersionFile() throws IOException {
      when(repositoryClient.fetchPythonVersion(VersionFixtures.TAG)).thenReturn("cpython-3.12\n");
      givenFile(VersionFixtures.staleProperties());

      assertThatThrownBy(() -> service.refresh(file, VersionFixtures.UV))
          .isInstanceOf(MalformedPythonVersionException.class)
          .hasMessageContaining(VersionFixtures.TAG)
          .hasMessageContaining("cpython-3.12");
    }

    @Test
    void anUnavailableUvRepositoryIsATransientFailure() throws IOException {
      when(resolvers.uvClient.fetchPythonDownloads(VersionFixtures.UV_VERSION))
          .thenThrow(new RepositoryFileUnavailableException(VersionFixtures.UV_VERSION, "crates/uv-python-managed/download-metadata.json", "HTTP 503", null));
      givenFile(VersionFixtures.staleProperties());

      assertThatThrownBy(() -> service.refresh(file, VersionFixtures.UV))
          .isInstanceOf(RepositoryFileUnavailableException.class);
    }
  }
}
