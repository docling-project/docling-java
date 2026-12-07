package ai.docling.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Differential test of {@link WcWidth#width(String)} against Python {@code wcwidth.wcswidth()},
 * using the corpus written by {@code generate_wcwidth_corpus.py}.
 */
class WcWidthCorpusTests {

  @Test
  void widthMatchesPythonForEveryCorpusLine() throws IOException {
    List<String> mismatches = new ArrayList<>();
    int lines = 0;
    try (InputStream in = WcWidthCorpusTests.class.getResourceAsStream("/export/wcwidth_corpus.tsv")) {
      assertThat(in).as("wcwidth_corpus.tsv").isNotNull();
      BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
      for (String line = reader.readLine(); line != null; line = reader.readLine()) {
        if (line.startsWith("#")) {
          continue;
        }
        String[] columns = line.split("\t");
        StringBuilder text = new StringBuilder();
        for (String hex : columns[0].split(" ")) {
          text.appendCodePoint(Integer.parseInt(hex, 16));
        }
        int expected = Integer.parseInt(columns[1]);
        int actual = WcWidth.width(text.toString());
        if (actual != expected) {
          mismatches.add(columns[0] + ": expected " + expected + " but was " + actual);
        }
        lines++;
      }
    }
    assertThat(lines).isPositive();
    assertThat(mismatches).isEmpty();
  }
}
