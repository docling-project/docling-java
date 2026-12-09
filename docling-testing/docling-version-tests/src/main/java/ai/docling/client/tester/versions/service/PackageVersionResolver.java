package ai.docling.client.tester.versions.service;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import ai.docling.client.tester.versions.client.LockfileClient;
import ai.docling.client.tester.versions.domain.LockedPackages;
import ai.docling.client.tester.versions.domain.ResolvedPackage;
import ai.docling.client.tester.versions.domain.TrackedPackage;
import ai.docling.client.tester.versions.domain.VersionProperties;

/**
 * Resolves the locked versions of Python packages from the {@code uv.lock} of a Docling Serve release. The lockfile is fetched once per call.
 */
@ApplicationScoped
class PackageVersionResolver {
  private final LockfileClient lockfileClient;

  PackageVersionResolver(LockfileClient lockfileClient) {
    this.lockfileClient = lockfileClient;
  }

  List<ResolvedPackage> resolve(VersionProperties properties) {
    return resolve(properties.tag(), properties.trackedPackages());
  }

  List<ResolvedPackage> resolve(String tag, List<TrackedPackage> trackedPackages) {
    var lockfile = this.lockfileClient.fetchLockfile(tag);

    return LockedPackages.parse(tag, lockfile).resolve(trackedPackages);
  }
}
