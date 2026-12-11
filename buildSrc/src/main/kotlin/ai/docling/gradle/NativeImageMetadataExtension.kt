package ai.docling.gradle

import org.gradle.api.provider.ListProperty

/** Project-level configuration for the docling-native-image convention plugin. */
abstract class NativeImageMetadataExtension {
  /** Exact exported package names to omit from generated reflection metadata. */
  abstract val excludedPackages: ListProperty<String>

  /** Binary names of classes to omit from generated reflection metadata, such as generated constant holders that nothing reflects on. */
  abstract val excludedClasses: ListProperty<String>

  /** Excludes non-model API packages without excluding their exported subpackages. */
  fun excludePackages(vararg packages: String) {
    excludedPackages.addAll(*packages)
  }

  /** Excludes single classes by binary name (`a.b.Outer$Inner`), without excluding their nested classes. */
  fun excludeClasses(vararg classes: String) {
    excludedClasses.addAll(*classes)
  }
}
