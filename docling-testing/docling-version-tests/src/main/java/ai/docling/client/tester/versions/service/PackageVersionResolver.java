package ai.docling.client.tester.versions.service;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import ai.docling.client.tester.versions.client.DoclingServeRepositoryClient;
import ai.docling.client.tester.versions.domain.LockedPackages;
import ai.docling.client.tester.versions.domain.ResolvedPackage;
import ai.docling.client.tester.versions.domain.TrackedPackage;

/**
 * Resolves the locked versions of Python packages from the {@code uv.lock} of a Docling Serve release. The lockfile is fetched once per call.
 */
@ApplicationScoped
class PackageVersionResolver {
  private final DoclingServeRepositoryClient repositoryClient;

  PackageVersionResolver(DoclingServeRepositoryClient repositoryClient) {
    this.repositoryClient = repositoryClient;
  }

  List<ResolvedPackage> resolve(String tag, List<TrackedPackage> trackedPackages) {
    var lockfile = this.repositoryClient.fetchLockfile(tag);

    return LockedPackages.parse(tag, lockfile).resolve(trackedPackages);
  }
}
