package ai.docling.client.tester.config;

import jakarta.enterprise.inject.Produces;

import io.quarkus.picocli.runtime.PicocliCommandLineFactory;

import picocli.CommandLine;

class PicocliConfig {
  // Matches enum-typed parameters in any case, so `serve-versions refresh` maps to Operation.REFRESH.
  @Produces
  CommandLine commandLine(PicocliCommandLineFactory factory) {
    return factory.create()
        .setCaseInsensitiveEnumValuesAllowed(true);
  }
}
