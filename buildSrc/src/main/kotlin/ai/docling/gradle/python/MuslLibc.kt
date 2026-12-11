package ai.docling.gradle.python

import java.io.File

import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters

/**
 * Whether the JVM that runs Gradle is linked against musl (such as on Alpine), where the glibc build of `uv` can't start.
 *
 * It looks at the libraries the JVM process has loaded rather than at the files on disk: a glibc distribution can have musl installed too
 * (Debian's `musl` package adds `/lib/ld-musl-*.so.1`), and that host must still count as glibc. A `ValueSource`, so the configuration cache
 * compares the answer, not the contents of `/proc/self/maps`, which differ in every process.
 */
abstract class MuslLibc : ValueSource<Boolean, ValueSourceParameters.None> {
  override fun obtain(): Boolean {
    val maps = File("/proc/self/maps")
    val isLinux = System.getProperty("os.name").lowercase().contains("linux")

    return isLinux && maps.canRead() && maps.useLines { usesMusl(it) }
  }

  internal companion object {
    /** Whether the memory map of a process (the lines of `/proc/<pid>/maps`) shows the musl dynamic loader. */
    fun usesMusl(mapsLines: Sequence<String>) = mapsLines.any { it.substringAfterLast('/').startsWith("ld-musl-") }
  }
}
