package ai.docling.client.tester.versions.service;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.docling.client.tester.versions.VersionFixtures;
import ai.docling.client.tester.versions.client.DoclingServeRepositoryClient;
import ai.docling.client.tester.versions.client.UvRepositoryClient;

/**
 * Builds the resolvers of {@link DoclingServeVersionsService} on top of mocked upstream clients.
 */
final class VersionResolvers {
  final DoclingServeRepositoryClient repositoryClient = mock(DoclingServeRepositoryClient.class);
  final UvRepositoryClient uvClient = mock(UvRepositoryClient.class);

  /**
   * Every tag uses Python 3.12 and the uv of {@link VersionFixtures#UV} downloads the patches of the excerpt, so the newest one is 3.12.16.
   */
  VersionResolvers() {
    when(this.repositoryClient.fetchPythonVersion(anyString())).thenReturn("3.12\n");
    when(this.uvClient.fetchPythonDownloads(VersionFixtures.UV_VERSION)).thenReturn(VersionFixtures.pythonDownloads());
  }

  DoclingServeVersionsService service() {
    return new DoclingServeVersionsService(new PackageVersionResolver(this.repositoryClient), new PythonVersionResolver(this.repositoryClient, this.uvClient));
  }
}
