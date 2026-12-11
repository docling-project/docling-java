package ai.docling.client.tester.versions.command;

import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;

import org.jspecify.annotations.Nullable;

import ai.docling.client.tester.versions.domain.UvVersion;

/**
 * The {@code --uv-version} option, shared by every command that resolves the Python versions so that its name, description and validation are defined
 * once. It is optional here because a mixin can't change that per command: each command checks it with {@link #require} when it needs it.
 */
public class UvVersionOption {
  @Option(names = {
      "--uv-version"
  }, converter = UvVersionConverter.class, description = {
      "The uv release (such as 0.13.13) that the build downloads Python with, normally the 'uv' version of gradle/libs.versions.toml.",
      "Required by serve-versions, and by --update-default-image.",
      "The newest Python patch release written to gradle.properties is the newest one that this uv release can download on every supported platform."
  })
  @Nullable
  UvVersion uvVersion;

  /**
   * The version, or {@code null} when the option wasn't given.
   */
  public @Nullable UvVersion value() {
    return this.uvVersion;
  }

  /**
   * The version, which the command can't run without.
   *
   * @throws ParameterException with the usage message if the option wasn't given
   */
  public UvVersion require(CommandSpec spec) {
    if (this.uvVersion == null) {
      throw new ParameterException(spec.commandLine(), "Missing required option: '--uv-version=<uvVersion>'");
    }

    return this.uvVersion;
  }
}
