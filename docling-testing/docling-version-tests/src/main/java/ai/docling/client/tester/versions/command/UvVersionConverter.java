package ai.docling.client.tester.versions.command;

import picocli.CommandLine.ITypeConverter;

import ai.docling.client.tester.versions.domain.UvVersion;

/**
 * Reads a {@code --uv-version} option. A malformed value is reported as a usage error.
 */
public class UvVersionConverter implements ITypeConverter<UvVersion> {
  @Override
  public UvVersion convert(String value) {
    return new UvVersion(value.strip());
  }
}
