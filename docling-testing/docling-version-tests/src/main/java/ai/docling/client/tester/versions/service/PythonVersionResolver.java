package ai.docling.client.tester.versions.service;

import jakarta.enterprise.context.ApplicationScoped;

import ai.docling.client.tester.versions.client.DoclingServeRepositoryClient;
import ai.docling.client.tester.versions.client.UvRepositoryClient;
import ai.docling.client.tester.versions.domain.PythonDownloads;
import ai.docling.client.tester.versions.domain.ResolvedPython;
import ai.docling.client.tester.versions.domain.UvVersion;

/**
 * Resolves the Python versions of the generated block: the {@code major.minor} from the {@code .python-version} of a Docling Serve release, and the
 * newest patch release of it that the uv release of the build can download on every supported platform.
 */
@ApplicationScoped
class PythonVersionResolver {
  private final DoclingServeRepositoryClient doclingServeClient;
  private final UvRepositoryClient uvClient;

  PythonVersionResolver(DoclingServeRepositoryClient doclingServeClient, UvRepositoryClient uvClient) {
    this.doclingServeClient = doclingServeClient;
    this.uvClient = uvClient;
  }

  ResolvedPython resolve(String tag, UvVersion uvVersion) {
    var minor = ResolvedPython.parseMinor(tag, this.doclingServeClient.fetchPythonVersion(tag));
    var patch = PythonDownloads.parse(uvVersion.value(), this.uvClient.fetchPythonDownloads(uvVersion.value()))
        .newestPatch(minor);

    return new ResolvedPython(minor, patch);
  }
}
