package ai.docling.client.tester.versions.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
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
import ai.docling.client.tester.versions.client.LockfileClient;
import ai.docling.client.tester.versions.client.LockfileUnavailableException;
import ai.docling.client.tester.versions.domain.AmbiguousLockedVersionException;
import ai.docling.client.tester.versions.domain.LockedPackageNotFoundException;
import ai.docling.client.tester.versions.domain.MalformedLockfileException;
import ai.docling.client.tester.versions.domain.VersionPropertiesException;
import ai.docling.client.tester.versions.service.DoclingServeVersionsService.RefreshResult;

class DoclingServeVersionsServiceTests {
  private static final String LIST_LINE = "doclingServeTrackedPackages=docling-slim,docling-core,tabulate,wcwidth";

  @TempDir
  Path directory;

  LockfileClient lockfileClient;
  DoclingServeVersionsService service;
  Path file;

  @BeforeEach
  void setUp() {
    this.lockfileClient = mock(LockfileClient.class);
    this.service = new DoclingServeVersionsService(new PackageVersionResolver(this.lockfileClient));
    this.file = this.directory.resolve("gradle.properties");
  }

  private void givenFile(String content) throws IOException {
    Files.writeString(this.file, content, StandardCharsets.ISO_8859_1);
  }

  private void givenTrackedList(String list) throws IOException {
    givenFile(content().replaceAll("(?m)^doclingServeTrackedPackages=.*$", "doclingServeTrackedPackages=" + list));
  }

  private void givenLockfile(String lockfile) {
    when(this.lockfileClient.fetchLockfile(VersionFixtures.TAG)).thenReturn(lockfile);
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

      assertThat(service.refresh(file))
          .extracting(RefreshResult::tag, RefreshResult::isChanged)
          .containsExactly("v1.41.0", true);

      assertThat(content())
          .isEqualTo(VersionFixtures.expectedProperties());
    }

    @Test
    void aSecondIdenticalRefreshLeavesTheFileUntouched() throws IOException {
      givenFile(VersionFixtures.staleProperties());
      givenLockfile(VersionFixtures.lockfile());
      service.refresh(file);
      var afterFirst = Files.readAllBytes(file);
      var modifiedAfterFirst = Files.getLastModifiedTime(file);

      assertThat(service.refresh(file).isChanged())
          .isFalse();

      assertThat(file)
          .hasBinaryContent(afterFirst);

      assertThat(Files.getLastModifiedTime(file))
          .isEqualTo(modifiedAfterFirst);

      verify(lockfileClient, times(2)).fetchLockfile(VersionFixtures.TAG);
    }

    @Test
    void addsTrackedPackagesOnTheSameTag() throws IOException {
      givenFile(VersionFixtures.expectedProperties());
      givenLockfile(VersionFixtures.lockfileWithPydantic());

      givenTrackedList("docling-slim,docling-core,tabulate,wcwidth,pydantic");
      service.refresh(file);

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
      service.refresh(file);

      assertThat(content())
          .isEqualTo(VersionFixtures.expectedProperties());
    }

    @Test
    void removesPackagesNoLongerTrackedOnTheSameTag() throws IOException {
      givenFile(VersionFixtures.expectedProperties());
      givenLockfile(VersionFixtures.lockfile());
      givenTrackedList("docling-slim,docling-core,tabulate");

      service.refresh(file);

      assertThat(content())
          .doesNotContain("wcwidthVersion")
          .contains("""
              tabulateVersion=0.10.0
              # END generated Docling Serve package versions
              """);
    }

    @Test
    void failsBeforeTheLookupWhenATrackedPropertyIsDefinedOutsideTheBlock() throws IOException {
      var original = "pydanticVersion=pinned-elsewhere\n" + VersionFixtures.expectedProperties().replace(LIST_LINE, LIST_LINE + ",pydantic");
      givenFile(original);

      assertThatThrownBy(() -> service.refresh(file))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("pydanticVersion");

      assertThat(file)
          .hasBinaryContent(original.getBytes(StandardCharsets.ISO_8859_1));

      verify(lockfileClient, never()).fetchLockfile(VersionFixtures.TAG);
    }

    @Test
    void keepsTheFilePermissions() throws IOException {
      givenFile(VersionFixtures.staleProperties());
      givenLockfile(VersionFixtures.lockfile());
      Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));

      service.refresh(file);

      assertThat(Files.getPosixFilePermissions(file))
          .isEqualTo(PosixFilePermissions.fromString("rw-r--r--"));

      assertThat(directory.toFile().list())
          .containsExactly("gradle.properties");
    }

    @Test
    void failsBeforeTheLookupAndWritesNothingForAnInvalidFile() throws IOException {
      var invalid = VersionFixtures.staleProperties() + "doclingServeTag=v2.0.0\n";
      givenFile(invalid);

      assertThatThrownBy(() -> service.refresh(file))
          .isInstanceOf(VersionPropertiesException.class);

      assertThat(file)
          .hasBinaryContent(invalid.getBytes(StandardCharsets.ISO_8859_1));

      verify(lockfileClient, never()).fetchLockfile(VersionFixtures.TAG);
    }

    @Test
    void failsBeforeTheLookupForCollidingNames() throws IOException {
      var colliding = VersionFixtures.staleProperties().replace("tabulate,wcwidth", "foo-1,foo1");
      givenFile(colliding);

      assertThatThrownBy(() -> service.refresh(file))
          .isInstanceOf(VersionPropertiesException.class)
          .hasMessageContaining("foo1Version");

      assertThat(file)
          .hasBinaryContent(colliding.getBytes(StandardCharsets.ISO_8859_1));

      verify(lockfileClient, never()).fetchLockfile(VersionFixtures.TAG);
    }

    @Test
    void writesNothingWhenAPackageIsMissingFromTheLockfile() throws IOException {
      var original = VersionFixtures.staleProperties().replace(LIST_LINE, LIST_LINE + ",no-such-package");
      givenFile(original);
      givenLockfile(VersionFixtures.lockfile());

      assertThatThrownBy(() -> service.refresh(file))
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

      assertThatThrownBy(() -> service.refresh(file))
          .isInstanceOf(AmbiguousLockedVersionException.class)
          .hasMessageContaining("1.15.0, 1.16.0");

      assertThat(file)
          .hasBinaryContent(original.getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void writesNothingForAMalformedLockfile() throws IOException {
      givenFile(VersionFixtures.staleProperties());
      givenLockfile("[[package");

      assertThatThrownBy(() -> service.refresh(file))
          .isInstanceOf(MalformedLockfileException.class);

      assertThat(file)
          .hasBinaryContent(VersionFixtures.staleProperties().getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void writesNothingWhenTheLockfileIsUnavailable() throws IOException {
      givenFile(VersionFixtures.staleProperties());
      when(lockfileClient.fetchLockfile(VersionFixtures.TAG)).thenThrow(new LockfileUnavailableException(VersionFixtures.TAG, "HTTP 503", null));

      assertThatThrownBy(() -> service.refresh(file))
          .isInstanceOf(LockfileUnavailableException.class);

      assertThat(file)
          .hasBinaryContent(VersionFixtures.staleProperties().getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void failsForAFileThatDoesNotExist() {
      assertThatThrownBy(() -> service.refresh(directory.resolve("missing.properties")))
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

      assertThat(service.verify(file))
          .satisfies(result -> assertThat(result.isCurrent()).isTrue());
    }

    @Test
    void rejectsStaleValuesWithoutWriting() throws IOException {
      givenFile(VersionFixtures.staleProperties());
      givenLockfile(VersionFixtures.lockfile());

      assertThat(service.verify(file).differences())
          .containsExactly(
              "stale doclingSlimVersion=2.100.0, expected 2.155.0", "stale tabulateVersion=0.9.0, expected 0.10.0", "stale wcwidthVersion=0.9.4, expected 0.9.5"
          );

      assertThat(file)
          .hasBinaryContent(VersionFixtures.staleProperties().getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void rejectsPropertiesOfPackagesNoLongerTracked() throws IOException {
      givenFile(VersionFixtures.expectedProperties().replace(LIST_LINE, "doclingServeTrackedPackages=docling-slim,docling-core,tabulate"));
      givenLockfile(VersionFixtures.lockfile());

      assertThat(service.verify(file).differences())
          .containsExactly("unexpected wcwidthVersion=0.9.5 (no longer tracked)");
    }

    @Test
    void rejectsMissingKeys() throws IOException {
      givenFile(VersionFixtures.expectedProperties().replace("wcwidthVersion=0.9.5\n", ""));
      givenLockfile(VersionFixtures.lockfile());

      assertThat(service.verify(file).differences())
          .containsExactly("missing wcwidthVersion=0.9.5");
    }
  }
}
