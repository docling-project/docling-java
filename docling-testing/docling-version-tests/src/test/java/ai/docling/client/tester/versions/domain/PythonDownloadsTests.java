package ai.docling.client.tester.versions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import ai.docling.client.tester.versions.VersionFixtures;

class PythonDownloadsTests {
  private final PythonDownloads downloads = PythonDownloads.parse(VersionFixtures.UV_VERSION, VersionFixtures.pythonDownloads());

  @Test
  void picksTheNewestStablePatchAvailableOnEveryPlatform() {
    // The excerpt also holds a 3.12.17 debug build, a 3.12.18 for one platform only, a 3.12.19rc1, an emscripten 3.12.20 and a PyPy 3.12.21.
    assertThat(this.downloads.newestPatch("3.12"))
        .isEqualTo("3.12.16");
  }

  @Test
  void comparesPatchesNumericallyNotAlphabetically() {
    var single = PythonDownloads.parse("0.0.1", twoPatches("3.12", 9, 10));

    assertThat(single.newestPatch("3.12"))
        .isEqualTo("3.12.10");
  }

  @Test
  void usesTheOtherMinorOnlyWhenAsked() {
    assertThat(this.downloads.newestPatch("3.13"))
        .isEqualTo("3.13.6");
  }

  @Test
  void failsWhenAMinorIsNotAvailableOnEveryPlatform() {
    assertThatThrownBy(() -> this.downloads.newestPatch("3.11"))
        .isInstanceOf(PythonVersionNotDownloadableException.class)
        .hasMessageContaining("uv 0.13.13")
        .hasMessageContaining("CPython 3.11")
        .hasMessageContaining("linux-x86_64");
  }

  @Test
  void failsForAMinorThatDoesNotExist() {
    assertThatThrownBy(() -> this.downloads.newestPatch("3.99"))
        .isInstanceOf(PythonVersionNotDownloadableException.class);
  }

  @Test
  void rejectsContentThatIsNotJson() {
    assertThatThrownBy(() -> PythonDownloads.parse("0.13.13", "<html>"))
        .isInstanceOf(MalformedPythonDownloadsException.class)
        .hasMessageContaining("uv 0.13.13");
  }

  @Test
  void rejectsJsonThatIsNotAnObject() {
    assertThatThrownBy(() -> PythonDownloads.parse("0.13.13", "[]"))
        .isInstanceOf(MalformedPythonDownloadsException.class)
        .hasMessageContaining("expected a JSON object");
  }

  @Test
  void ignoresEntriesWithoutTheExpectedFields() {
    assertThatThrownBy(() -> PythonDownloads.parse("0.13.13", "{\"x\": {\"name\": \"cpython\"}, \"y\": 1}").newestPatch("3.12"))
        .isInstanceOf(PythonVersionNotDownloadableException.class);
  }

  @Test
  void treatsAnAbsentVariantAsTheDefaultBuild() {
    var withoutVariant = PythonDownloads.parse("0.0.1", twoPatches("3.12", 3, 4).replace(",\"variant\":null", ""));

    assertThat(withoutVariant.newestPatch("3.12"))
        .isEqualTo("3.12.4");
  }

  @Test
  void ignoresNonDefaultVariants() {
    var debugOnly = PythonDownloads.parse("0.0.1", twoPatches("3.12", 3, 4).replace("\"variant\":null", "\"variant\":\"debug\""));

    assertThatThrownBy(() -> debugOnly.newestPatch("3.12"))
        .isInstanceOf(PythonVersionNotDownloadableException.class);
  }

  @Test
  void ignoresCpuSpecificBuilds() {
    // As if python-build-standalone had published 3.12.4 for x86_64 v3 CPUs only, which older CPUs can't run
    var baseline = twoPatches("3.12", 3, 3);
    var v3Only = twoPatches("3.12", 4, 4).replace("\"family\":\"x86_64\"}", "\"family\":\"x86_64\",\"variant\":\"v3\"}")
        .replace("\"k", "\"v3-k");
    var downloads = PythonDownloads.parse("0.0.1", baseline.substring(0, baseline.length() - 1) + "," + v3Only.substring(1));

    assertThat(downloads.newestPatch("3.12"))
        .isEqualTo("3.12.3");
  }

  private static String twoPatches(String minor, int first, int second) {
    var parts = minor.split("\\.");
    var builder = new StringBuilder("{");
    var index = 0;

    for (var platform : PythonDownloads.REQUIRED_PLATFORMS) {
      for (var patch : new int[]{
          first,
          second
      }) {
        builder.append((index++ > 0) ? "," : "")
            .append("\"k%d\": {\"name\":\"cpython\",\"arch\":{\"family\":\"%s\"},\"os\":\"%s\",\"libc\":\"%s\",\"major\":%s,\"minor\":%s,\"patch\":%d,\"prerelease\":\"\",\"variant\":null}"
                .formatted(index, platform.arch(), platform.os(), platform.libc(), parts[0], parts[1], patch));
      }
    }

    return builder.append("}").toString();
  }
}
