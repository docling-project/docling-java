package ai.docling.client.tester.versions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class TrackedPackageTests {
  @Test
  void keepsListOrderAndDerivesPropertyNames() {
    assertThat(TrackedPackage.listOf(List.of("wcwidth", "Docling_Core", "ruamel.yaml")))
        .extracting(TrackedPackage::propertyName)
        .containsExactly("wcwidthVersion", "doclingCoreVersion", "ruamelYamlVersion");
  }

  @Test
  void rejectsNamesThatNormalizeToTheSamePackage() {
    assertThatThrownBy(() -> TrackedPackage.listOf(List.of("docling-core", "tabulate", "Docling_Core")))
        .isInstanceOf(VersionPropertiesException.class)
        .hasMessageContaining("'docling-core' is tracked more than once")
        .hasMessageContaining("docling-core, Docling_Core");
  }

  @Test
  void rejectsDistinctNamesThatDeriveTheSameProperty() {
    assertThatThrownBy(() -> TrackedPackage.listOf(List.of("foo-1", "foo1")))
        .isInstanceOf(VersionPropertiesException.class)
        .hasMessageContaining("foo1Version")
        .hasMessageContaining("foo-1, foo1");
  }

  @Test
  void rejectsBlankAndInvalidNames() {
    assertThatThrownBy(() -> TrackedPackage.listOf(List.of("wcwidth", "")))
        .isInstanceOf(VersionPropertiesException.class)
        .hasMessageContaining("not a valid Python package name");

    assertThatThrownBy(() -> TrackedPackage.listOf(List.of("not a package")))
        .isInstanceOf(VersionPropertiesException.class)
        .hasMessageContaining("'not a package'");
  }
}
