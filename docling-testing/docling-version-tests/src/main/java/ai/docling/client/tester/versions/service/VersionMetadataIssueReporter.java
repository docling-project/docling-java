package ai.docling.client.tester.versions.service;

import java.io.IOException;
import java.util.Optional;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;

import jakarta.enterprise.context.ApplicationScoped;

import org.kohsuke.github.GHIssue;
import org.kohsuke.github.GHIssueState;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GitHubBuilder;

import ai.docling.client.tester.config.Config;
import ai.docling.client.tester.versions.domain.AmbiguousLockedVersionException;
import ai.docling.client.tester.versions.domain.LockedPackageNotFoundException;
import ai.docling.client.tester.versions.domain.MalformedLockfileException;
import ai.docling.client.tester.versions.domain.VersionMetadataException;

import io.quarkus.logging.Log;

/**
 * Opens or comments on a deduplicated GitHub issue when resolving tracked package versions for a newer Docling Serve candidate tag fails.
 */
@ApplicationScoped
public class VersionMetadataIssueReporter {
  static final String TITLE_PREFIX = "[Docling Serve Version Metadata]";
  static final String LABEL_AUTOMATION = "automation";
  static final String LABEL_AREA_DOCLING_SERVE = "area:docling-serve";

  private final Config config;

  public VersionMetadataIssueReporter(Config config) {
    this.config = config;
  }

  public void reportCandidateFailure(String candidateTag, VersionMetadataException failure) throws IOException {
    var repo = openRepository();
    var body = formatBody(candidateTag, failure);
    var existing = findExistingIssue(repo, candidateTag);

    if (existing.isPresent()) {
      var issue = existing.get();
      issue.comment(formatComment(candidateTag, body));
      Log.infof("Commented on existing version-metadata GitHub issue: %s", issue.getHtmlUrl());
    }
    else {
      var title = formatTitle(candidateTag);
      var issue = repo.createIssue(title)
          .label(LABEL_AUTOMATION)
          .label(LABEL_AREA_DOCLING_SERVE)
          .body(body)
          .create();
      Log.infof("Created version-metadata GitHub issue: %s", issue.getHtmlUrl());
    }
  }

  protected GHRepository openRepository() throws IOException {
    var github = new GitHubBuilder().withOAuthToken(System.getenv("GITHUB_TOKEN")).build();

    return github.getRepository(this.config.github().issueCreation().repoPath());
  }

  private Optional<GHIssue> findExistingIssue(GHRepository repo, String candidateTag) {
    var tagPattern = Pattern.compile("(^|\\s)%s($|\\s)".formatted(Pattern.quote(candidateTag)));
    var openAutomationIssues = repo.queryIssues()
        .state(GHIssueState.OPEN)
        .label(LABEL_AUTOMATION)
        .list();

    // Streams lazily, so paging stops at the first match.
    return StreamSupport.stream(Spliterators.spliteratorUnknownSize(openAutomationIssues.iterator(), Spliterator.ORDERED), false)
        .filter(issue -> Optional.ofNullable(issue.getTitle())
            .filter(title -> title.startsWith(TITLE_PREFIX) && tagPattern.matcher(title).find())
            .isPresent())
        .findFirst();
  }

  static String formatTitle(String candidateTag) {
    return "%s Failed to resolve package versions for %s".formatted(TITLE_PREFIX, candidateTag);
  }

  static String formatBody(String candidateTag, VersionMetadataException failure) {
    return switch (failure) {
      case LockedPackageNotFoundException e ->
          """
              Failed to resolve locked package versions for candidate Docling Serve tag `%s`.

              - **Candidate tag:** `%s`
              - **Package:** `%s`
              - **Reason:** Package is missing from `uv.lock`
              - **Details:** %s

              The pinned `doclingServeTag` and generated package versions were left unchanged.
              """.formatted(candidateTag, candidateTag, e.packageName(), e.getMessage());
      case AmbiguousLockedVersionException e ->
          """
              Failed to resolve locked package versions for candidate Docling Serve tag `%s`.

              - **Candidate tag:** `%s`
              - **Package:** `%s`
              - **Reason:** Package has multiple locked versions selected by environment markers (`%s`)
              - **Details:** %s

              The pinned `doclingServeTag` and generated package versions were left unchanged.
              """.formatted(candidateTag, candidateTag, e.packageName(), String.join(", ", e.candidates()), e.getMessage());
      case MalformedLockfileException e ->
          """
              Failed to resolve locked package versions for candidate Docling Serve tag `%s`.

              - **Candidate tag:** `%s`
              - **Reason:** Malformed `uv.lock` (%s)
              - **Details:** %s

              The pinned `doclingServeTag` and generated package versions were left unchanged.
              """.formatted(candidateTag, candidateTag, e.reason(), e.getMessage());
      default ->
          """
              Failed to resolve locked package versions for candidate Docling Serve tag `%s`.

              - **Candidate tag:** `%s`
              - **Reason:** Lockfile lookup failed
              - **Details:** %s

              The pinned `doclingServeTag` and generated package versions were left unchanged.
              """.formatted(candidateTag, candidateTag, failure.getMessage());
    };
  }

  private static String formatComment(String candidateTag, String body) {
    return """
        Repeat version-test run still failed to resolve package versions for `%s`.

        %s
        """.formatted(candidateTag, body);
  }
}
