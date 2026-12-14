package ai.docling.client.tester.parity.service;

import java.io.IOException;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;

import org.kohsuke.github.GHIssue;
import org.kohsuke.github.GHIssueComment;
import org.kohsuke.github.GHIssueState;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GitHubBuilder;

import ai.docling.client.tester.config.Config;
import ai.docling.client.tester.parity.domain.ModelParityReport;

import io.quarkus.logging.Log;

/**
 * Keeps one open GitHub issue in step with the model parity report.
 * <p>
 * While the report has drift findings or notes, it opens the issue, or updates the title and description of the open one in place, without commenting.
 * Once a report is empty, it comments with the checked docling-core version and closes the issue, keeping the last report in the description. If a later
 * report has findings again, it opens a new issue.
 * <p>
 * The issue is recognized by {@link #BODY_MARKER} in its description, not by its title, so renaming it doesn't create a duplicate.
 */
@ApplicationScoped
public class ModelParityIssueReporter {
  static final String TITLE_PREFIX = "[Docling Core Model Parity]";
  static final String LABEL_AUTOMATION = "automation";
  static final String LABEL_MODULE_DOCLING_CORE = "module:docling-core";
  static final String BODY_MARKER = "<!-- docling-java:model-parity-issue -->";

  // GitHub rejects issue bodies over 65,536 characters.
  static final int MAX_BODY_LENGTH = 60_000;

  private final Config config;

  public ModelParityIssueReporter(Config config) {
    this.config = config;
  }

  /**
   * Opens, updates or closes the model parity issue for a report.
   *
   * @param report the report
   * @throws IOException if GitHub can't be reached or rejects a change
   */
  public void report(ModelParityReport report) throws IOException {
    var repo = openRepository();
    var existing = findExistingIssue(repo);

    if (report.isInSync()) {
      if (existing.isPresent()) {
        close(existing.get(), report);
      }

      return;
    }

    var title = formatTitle(report);
    var body = formatBody(report);

    if (existing.isEmpty()) {
      var issue = repo.createIssue(title)
          .label(LABEL_AUTOMATION)
          .label(LABEL_MODULE_DOCLING_CORE)
          .body(body)
          .create();
      Log.infof("Created the model parity GitHub issue: %s", issue.getHtmlUrl());
      return;
    }

    var issue = existing.get();

    if (!title.equals(issue.getTitle())) {
      issue.setTitle(title);
    }

    if (!body.equals(issue.getBody())) {
      issue.setBody(body);
      Log.infof("Updated the model parity GitHub issue: %s", issue.getHtmlUrl());
    }
    else {
      Log.infof("The model parity GitHub issue is current: %s", issue.getHtmlUrl());
    }
  }

  protected GHRepository openRepository() throws IOException {
    var github = new GitHubBuilder().withOAuthToken(System.getenv("GITHUB_TOKEN")).build();

    return github.getRepository(this.config.github().issueCreation().repoPath());
  }

  // A previous run may have commented and then failed to close, so the comment is only posted once.
  private static void close(GHIssue issue, ModelParityReport report) throws IOException {
    var comment = formatClosingComment(report);
    var commented = false;

    for (GHIssueComment existing : issue.queryComments().list()) {
      if (comment.equals(existing.getBody())) {
        commented = true;
        break;
      }
    }

    if (!commented) {
      issue.comment(comment);
    }

    issue.close();
    Log.infof("Closed the model parity GitHub issue: %s", issue.getHtmlUrl());
  }

  // GitHub's issues endpoint also returns pull requests, so those are skipped.
  private static Optional<GHIssue> findExistingIssue(GHRepository repo) {
    for (var issue : repo.queryIssues()
        .state(GHIssueState.OPEN)
        .label(LABEL_AUTOMATION)
        .label(LABEL_MODULE_DOCLING_CORE)
        .list()) {
      if (!issue.isPullRequest() && (issue.getBody() != null) && issue.getBody().contains(BODY_MARKER)) {
        return Optional.of(issue);
      }
    }

    return Optional.empty();
  }

  static String formatTitle(ModelParityReport report) {
    return "%s Comparison with docling-core %s".formatted(TITLE_PREFIX, report.doclingCoreVersion());
  }

  static String formatClosingComment(ModelParityReport report) {
    return "Checked docling-core %s: no drift findings and no notes. Closing this issue.".formatted(report.doclingCoreVersion());
  }

  static String formatBody(ModelParityReport report) {
    var footer = """

        ---

        Reported by the weekly Version tests workflow, which checks `main` with the docling-core version pinned in its `gradle.properties`. This description is updated in place while drift findings or notes remain. The issue is closed once a run finds neither, and a new one is opened if they come back.

        To reproduce, run `./gradlew --no-daemon :docling-version-tests:reportDoclingModelParity` (the weekly report, which succeeds with findings) or `:docling-version-tests:checkDoclingModelParity` (the strict check, which fails on drift findings) on JDK 21+.

        %s
        """
        .formatted(BODY_MARKER);
    var markdown = report.toMarkdown();
    var room = MAX_BODY_LENGTH - footer.length();

    if (markdown.length() > room) {
      var notice = "\n\n_The report is too long for an issue and was cut. Run the check locally for the full report._\n";
      markdown = markdown.substring(0, markdown.lastIndexOf('\n', room - notice.length())) + notice;
    }

    return markdown + footer;
  }
}
