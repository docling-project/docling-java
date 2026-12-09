package ai.docling.client.tester.versions.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PackageNamesTests {
  @ParameterizedTest
  @CsvSource({
      "docling-slim,docling-slim,doclingSlimVersion",
      "docling-core,docling-core,doclingCoreVersion",
      "wcwidth,wcwidth,wcwidthVersion",
      "WCWidth,wcwidth,wcwidthVersion",
      "Docling_Core,docling-core,doclingCoreVersion",
      "ruamel.yaml,ruamel-yaml,ruamelYamlVersion",
      "typing__extensions,typing-extensions,typingExtensionsVersion",
      "a._-b,a-b,aBVersion",
      "  tabulate  ,tabulate,tabulateVersion",
      "foo-1,foo-1,foo1Version"
  })
  void normalizesNamesAndDerivesPropertyNames(String name, String expectedNormalized, String expectedProperty) {
    var normalized = PackageNames.normalize(name);

    assertThat(normalized)
        .isEqualTo(expectedNormalized);

    assertThat(PackageNames.propertyName(normalized))
        .isEqualTo(expectedProperty);
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "",
      "-",
      "has space",
      "semi;colon",
      "equals=sign"
  })
  void rejectsInvalidNames(String name) {
    assertThat(PackageNames.isValid(PackageNames.normalize(name)))
        .isFalse();
  }
}
