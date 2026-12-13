package ai.docling.client.tester.model.service;

import java.io.IOException;
import java.util.Optional;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;

import jakarta.enterprise.context.ApplicationScoped;

import org.jspecify.annotations.Nullable;
import org.kohsuke.github.GHIssue;
import org.kohsuke.github.GHIssueState;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GitHubBuilder;

import ai.docling.client.tester.config.Config;
import ai.docling.client.tester.model.domain.ModelParityReport;

import io.quarkus.logging.Log;

/**
 * Keeps one open GitHub issue in step with the model parity report.
 * <p>
 * When the Java model differs from the schema, it opens the issue, or updates the title and description of the open one. It comments only when the
 * differences themselves changed, so that a docling-core bump that changes nothing doesn't notify anyone. When the Java model matches the schema again,
 * it comments on the open issue and closes it.
 */
@ApplicationScoped
public class ModelParityIssueReporter {
  static final String TITLE_PREFIX = "[Docling Core Model Parity]";
  static final String LABEL_AUTOMATION = "automation";
  static final String LABEL_MODULE_DOCLING_CORE = "module:docling-core";

  // GitHub rejects issue bodies over 65,536 characters.
  static final int MAX_BODY_LENGTH = 60_000;

  private static final String FINGERPRINT_MARKER = "<!-- docling-model-parity-fingerprint: %s -->";
  private static final Pattern FINGERPRINT = Pattern.compile("<!-- docling-model-parity-fingerprint: ([0-9a-f]+) -->");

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
        var issue = existing.get();
        issue.comment("%s. Closing this issue.".formatted(report.summary()));
        issue.close();
        Log.infof("Closed the model parity GitHub issue: %s", issue.getHtmlUrl());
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
    var previousFingerprint = fingerprintOf(issue.getBody());

    if (!title.equals(issue.getTitle())) {
      issue.setTitle(title);
    }

    if (!body.equals(issue.getBody())) {
      issue.setBody(body);
    }

    if (!report.fingerprint().equals(previousFingerprint)) {
      issue.comment("The differences changed: %s. The description has the current report.".formatted(report.summary()));
      Log.infof("Updated the model parity GitHub issue with new differences: %s", issue.getHtmlUrl());
    }
    else {
      Log.infof("The differences are unchanged; the model parity GitHub issue is current: %s", issue.getHtmlUrl());
    }
  }

  protected GHRepository openRepository() throws IOException {
    var github = new GitHubBuilder().withOAuthToken(System.getenv("GITHUB_TOKEN")).build();

    return github.getRepository(this.config.github().issueCreation().repoPath());
  }

  private static Optional<GHIssue> findExistingIssue(GHRepository repo) {
    var openAutomationIssues = repo.queryIssues()
        .state(GHIssueState.OPEN)
        .label(LABEL_AUTOMATION)
        .list();

    // Streams lazily, so paging stops at the first match.
    return StreamSupport.stream(Spliterators.spliteratorUnknownSize(openAutomationIssues.iterator(), Spliterator.ORDERED), false)
        .filter(issue -> (issue.getTitle() != null) && issue.getTitle().startsWith(TITLE_PREFIX))
        .findFirst();
  }

  static String formatTitle(ModelParityReport report) {
    return "%s Java model lags behind docling-core %s".formatted(TITLE_PREFIX, report.doclingCoreVersion());
  }

  static String formatBody(ModelParityReport report) {
    var footer = """

        ---

        Reported by the weekly Version tests workflow. To reproduce locally, run `./gradlew --no-daemon :docling-version-tests:checkDoclingModelParity` (Gradle on JDK 21+). This issue is updated while the differences remain and closed once the Java model matches the schema.

        %s
        """
        .formatted(FINGERPRINT_MARKER.formatted(report.fingerprint()));
    var markdown = report.toMarkdown();
    var room = MAX_BODY_LENGTH - footer.length();

    if (markdown.length() > room) {
      var notice = "\n\n_The report is too long for an issue and was cut. Run the check locally for the full report._\n";
      markdown = markdown.substring(0, markdown.lastIndexOf('\n', room - notice.length())) + notice;
    }

    return markdown + footer;
  }

  static @Nullable String fingerprintOf(@Nullable String body) {
    if (body == null) {
      return null;
    }

    var matcher = FINGERPRINT.matcher(body);

    return matcher.find() ? matcher.group(1) : null;
  }
}
