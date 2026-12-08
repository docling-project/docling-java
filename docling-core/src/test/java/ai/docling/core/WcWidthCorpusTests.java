package ai.docling.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/**
 * Differential test of {@link WcWidth#width(String)} against Python {@code wcwidth.wcswidth()},
 * using the corpus written by {@code generate_wcwidth_corpus.py}.
 */
class WcWidthCorpusTests {

  @Test
  void widthMatchesPythonForEveryCorpusLine() throws IOException {
    List<String> lines;

    try (InputStream in = WcWidthCorpusTests.class.getResourceAsStream("/export/wcwidth_corpus.tsv")) {
      assertThat(in).as("wcwidth_corpus.tsv").isNotNull();
      BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
      lines = reader.lines().filter(line -> !line.startsWith("#")).toList();
    }

    List<String> mismatches = lines.stream().flatMap(line -> mismatch(line).stream()).toList();
    assertThat(lines).isNotEmpty();
    assertThat(mismatches).isEmpty();
  }

  /** A corpus line is the code points in hex, a tab, and the width Python computes. */
  private static Optional<String> mismatch(String line) {
    String[] columns = line.split("\t");
    int[] codePoints = Arrays.stream(columns[0].split(" ")).mapToInt(hex -> Integer.parseInt(hex, 16)).toArray();
    int expected = Integer.parseInt(columns[1]);
    int actual = WcWidth.width(new String(codePoints, 0, codePoints.length));
    return (actual != expected) ? Optional.of(columns[0] + ": expected " + expected + " but was " + actual) : Optional.empty();
  }
}
