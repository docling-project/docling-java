package ai.docling.client.tester.config;

import picocli.CommandLine.ParseResult;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

import ai.docling.client.tester.service.results.GithubIssueResultsHandler;
import ai.docling.client.tester.service.results.MarkdownFileResultsHandler;

public class GithubResultsHandlerConfig {
  @Produces
  @ApplicationScoped
  GithubIssueResultsHandler githubIssueResultsHandler(Config config, MarkdownFileResultsHandler markdownHandler, ParseResult parseResult) {
    return new GithubIssueResultsHandler(config, markdownHandler, parseResult.matchedOptionValue("create-github-issue", false));
  }
}
