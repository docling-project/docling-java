package ai.docling.core;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import com.fasterxml.jackson.databind.ObjectMapper;

import ai.docling.core.DoclingDocument.BaseTextItem;
import ai.docling.core.DoclingDocument.CodeItem;

/**
 * Tests {@link DoclingDocument#toMarkdown()} and {@link DoclingDocument#toText()} against golden
 * files that Python docling-core writes at build time (see {@code docling-core/src/test/scripts/export/generate_golden_files.py}
 * and the {@code generateGoldenFiles} task of {@code docling-core}).
 */
class DoclingDocumentExportTests {
  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

  static Stream<String> goldenFiles() {
    var manifestCases = resource("golden_sources.tsv").lines()
        .filter(line -> !line.isBlank() && !line.startsWith("#"))
        .map(line -> line.split("\t", 2)[0]);

    // The tracks document is built in generate_golden_files.py, so it is not in the manifest.
    return Stream.concat(manifestCases, Stream.of("tracks"));
  }

  @ParameterizedTest
  @MethodSource("goldenFiles")
  void toMarkdownMatchesPython(String name) throws IOException {
    DoclingDocument doc = MAPPER.readValue(resource(name + ".json"), DoclingDocument.class);
    assertMarkdownMatchesPython(doc, resource(name + ".md"));
  }

  @ParameterizedTest
  @MethodSource("goldenFiles")
  void toTextMatchesPython(String name) throws IOException {
    DoclingDocument doc = MAPPER.readValue(resource(name + ".json"), DoclingDocument.class);
    assertThat(doc.toText()).isEqualTo(resource(name + ".txt"));
  }

  @ParameterizedTest
  @MethodSource("goldenFiles")
  void goldenFilesReadWithJackson3(String name) {
    DoclingDocument doc = JSON_MAPPER.readValue(resource(name + ".json"), DoclingDocument.class);
    assertMarkdownMatchesPython(doc, resource(name + ".md"));
  }

  private static void assertMarkdownMatchesPython(DoclingDocument doc, String expected) {
    // Before 2.109.0 Python kept code_language in JSON but omitted it from every opening fence.
    // Compare the entire alternate export so backticks inside code and all other content stay exact.
    assertThat(doc).satisfiesAnyOf(
        document -> assertThat(document.toMarkdown()).isEqualTo(expected), document -> assertThat(exportWithoutCodeLanguages(document)).isEqualTo(expected)
    );
  }

  private static String exportWithoutCodeLanguages(DoclingDocument doc) {
    var texts = doc.getTexts()
        .stream()
        .map(DoclingDocumentExportTests::omitCodeLanguage)
        .toList();

    return doc.toBuilder()
        .clearTexts()
        .texts(texts)
        .build()
        .toMarkdown();
  }

  private static BaseTextItem omitCodeLanguage(BaseTextItem item) {
    if (item instanceof CodeItem code) {
      return code.toBuilder()
          .codeLanguage(null)
          .build();
    }

    return item;
  }

  @Test
  void legacyMarkdownOmitsOnlyTheOpeningFenceLanguage() throws IOException {
    var doc = MAPPER.readValue("""
        {
          "name": "nested fences",
          "body": {"self_ref": "#/body", "children": [{"$ref": "#/texts/0"}]},
          "texts": [{"self_ref": "#/texts/0", "label": "code", "text": "```python\\nx = 1\\n```", "code_language": "Markdown"}]
        }
        """, DoclingDocument.class);

    assertMarkdownMatchesPython(doc, """
        ````
        ```python
        x = 1
        ```
        ````""");
    assertThat(doc.toMarkdown()).isEqualTo("""
        ````markdown
        ```python
        x = 1
        ```
        ````""");
  }

  @Test
  void markdownLabelsOnlyFencedCodeWithAKnownLanguage() throws IOException {
    var doc = MAPPER.readValue("""
        {
          "name": "code",
          "body": {"self_ref": "#/body", "children": [
            {"$ref": "#/texts/0"}, {"$ref": "#/texts/1"}, {"$ref": "#/texts/2"}, {"$ref": "#/groups/0"}
          ]},
          "groups": [{"self_ref": "#/groups/0", "label": "inline", "children": [{"$ref": "#/texts/3"}]}],
          "texts": [
            {"self_ref": "#/texts/0", "label": "code", "text": "a```b", "code_language": "JavaScript"},
            {"self_ref": "#/texts/1", "label": "code", "text": "x", "code_language": "unknown"},
            {"self_ref": "#/texts/2", "label": "code", "text": "y"},
            {"self_ref": "#/texts/3", "label": "code", "text": "z", "code_language": "Python"}
          ]
        }
        """, DoclingDocument.class);

    assertThat(doc.toMarkdown()).isEqualTo("""
        ````javascript
        a```b
        ````

        ```
        x
        ```

        ```
        y
        ```

        `z`""");
    assertThat(doc.toText()).isEqualTo("a```b\n\nx\n\ny\n\nz");
  }

  @Test
  void trackMediaReferencesSurviveJacksonRoundTrip() throws IOException {
    var original = MAPPER.readValue(resource("tracks.json"), DoclingDocument.class);
    var reloaded = JSON_MAPPER.readValue(MAPPER.writeValueAsString(original), DoclingDocument.class);

    assertThat(reloaded.getTracks())
        .extracting(DoclingDocument.TrackItem::getLabel)
        .containsExactly(DoclingDocument.DocItemLabel.TRACK, DoclingDocument.DocItemLabel.TRACK);
    assertThat(reloaded.getTracks().get(0).getVideo().getUri()).isEqualTo("interview.mp4");
    assertThat(reloaded.getTracks().get(1).getAudio().getUri()).isEqualTo("closing.mp3");
  }

  @Test
  void legacyAnnotationsRenderLikeTheMetaPythonMigratesThemTo() throws IOException {
    String json = """
        {
          "schema_name": "DoclingDocument",
          "version": "1.12.0",
          "name": "legacy",
          "body": {"self_ref": "#/body", "children": [{"$ref": "#/pictures/0"}], "content_layer": "body",
                   "name": "_root_", "label": "unspecified"},
          "pictures": [{
            "self_ref": "#/pictures/0", "parent": {"$ref": "#/body"}, "children": [], "content_layer": "body",
            "label": "picture", "prov": [], "captions": [], "references": [], "footnotes": [],
            "annotations": [
              {"kind": "description", "text": "A bar chart", "provenance": "model"},
              {"kind": "classification", "provenance": "model",
               "predicted_classes": [{"class_name": "pie_chart", "confidence": 0.2},
                                     {"class_name": "bar_chart", "confidence": 0.7}]}
            ]
          }]
        }
        """;
    DoclingDocument doc = MAPPER.readValue(json, DoclingDocument.class);
    assertThat(doc.toMarkdown()).isEqualTo("<!-- image -->\n\nA bar chart\n\nBar chart");
    assertThat(doc.toText()).isEqualTo("A bar chart\n\nBar chart");
  }

  @Test
  void toMarkdownAndToTextCacheTheResultOfTheFirstCall() throws IOException {
    DoclingDocument doc = MAPPER.readValue(resource("dummy_doc.json"), DoclingDocument.class);
    String jackson2Before = MAPPER.writeValueAsString(doc);
    String jackson3Before = JSON_MAPPER.writeValueAsString(doc);

    String markdown = doc.toMarkdown();
    String text = doc.toText();

    assertThat(doc.toMarkdown()).isSameAs(markdown);
    assertThat(doc.toText()).isSameAs(text);

    String jackson2Json = MAPPER.writeValueAsString(doc);
    String jackson3Json = JSON_MAPPER.writeValueAsString(doc);
    assertThat(jackson2Json).doesNotContain("cachedMarkdown", "cachedText");
    assertThat(jackson3Json).doesNotContain("cachedMarkdown", "cachedText");
    assertThat(MAPPER.readTree(jackson2Json)).isEqualTo(MAPPER.readTree(jackson2Before));
    assertThat(JSON_MAPPER.readTree(jackson3Json)).isEqualTo(JSON_MAPPER.readTree(jackson3Before));

    DoclingDocument fromJackson2 = MAPPER.readValue(jackson2Json, DoclingDocument.class);
    DoclingDocument fromJackson3 = JSON_MAPPER.readValue(jackson3Json, DoclingDocument.class);
    assertThat(fromJackson2.toMarkdown()).isEqualTo(markdown);
    assertThat(fromJackson2.toText()).isEqualTo(text);
    assertThat(fromJackson3.toMarkdown()).isEqualTo(markdown);
    assertThat(fromJackson3.toText()).isEqualTo(text);

    DoclingDocument copy = doc.toBuilder().build();
    assertThat(copy.toMarkdown()).isEqualTo(markdown).isNotSameAs(markdown);
    assertThat(copy.toText()).isEqualTo(text).isNotSameAs(text);

    assertThat(doc.toString()).doesNotContain("cachedMarkdown", "cachedText");
    assertThat(Arrays.stream(DoclingDocument.Builder.class.getDeclaredMethods()).map(Method::getName))
        .doesNotContain("cachedMarkdown", "cachedText");
  }

  /**
   * Expected values were produced by Python 3.13 ({@code str.capitalize()}).
   */
  @ParameterizedTest
  @CsvSource({
      "'\u039F\u03A3', '\u039F\u03C2'", // Greek final sigma after a cased letter
      "'\u03BF\u03C3', '\u039F\u03C3'",
      "'\u0391\u03A3 \u0399\u03A3', '\u0391\u03C2 \u03B9\u03C2'",
      "'\u00DF_shape', 'Ss_shape'", // sharp s titlecases to Ss
      "'\uFB01x', 'Fix'", // fi ligature
      "'\u0149', '\u02BCN'",
      "'\u01C4x', '\u01C5x'",
      "'\u0130', '\u0130'", // dotted capital I lowercases to two code points
      "'bar_chart', 'Bar_chart'",
      "'', ''"
  })
  void capitalizeMatchesPython(String input, String expected) {
    assertThat(PyStrings.capitalize(input)).isEqualTo(expected);
  }

  /**
   * Classification labels are rendered with {@code _humanize_text()} (underscores to spaces, then
   * {@code str.capitalize()}) in Python docling-core. Expected values were produced by
   * docling-core 2.108.0 {@code export_to_markdown()} and {@code export_to_text()}.
   */
  @ParameterizedTest
  @CsvSource({
      "'\u039F\u03A3', '\u039F\u03C2'",
      "'\u00DF_shape', 'Ss shape'",
      "'\uFB01x', 'Fix'",
      "'bar_chart', 'Bar chart'"
  })
  void classificationLabelsAreCapitalizedLikePython(String className, String expected) throws IOException {
    String json = """
        {
          "schema_name": "DoclingDocument",
          "version": "1.12.0",
          "name": "classification",
          "body": {"self_ref": "#/body", "children": [{"$ref": "#/pictures/0"}], "content_layer": "body",
                   "name": "_root_", "label": "unspecified"},
          "pictures": [{
            "self_ref": "#/pictures/0", "parent": {"$ref": "#/body"}, "children": [], "content_layer": "body",
            "label": "picture",
            "meta": {"classification": {"predictions": [{"confidence": 0.9, "created_by": "classifier", "class_name": "%s"}]}}
          }]
        }
        """.formatted(className);
    DoclingDocument doc = MAPPER.readValue(json, DoclingDocument.class);
    assertThat(doc.toMarkdown()).isEqualTo("<!-- image -->\n\n" + expected);
    assertThat(doc.toText()).isEqualTo(expected);
  }

  @Test
  void hyperlinksWithUnsafeSchemesKeepOnlyTheirText() {
    assertThat(MarkdownSerializer.isSafeHyperlink("https://example.com")).isTrue();
    assertThat(MarkdownSerializer.isSafeHyperlink("#section")).isTrue();
    assertThat(MarkdownSerializer.isSafeHyperlink(" javascript:alert(1)")).isFalse();
    assertThat(MarkdownSerializer.isSafeHyperlink("data:text/html,x")).isFalse();
    assertThat(MarkdownSerializer.markdownLinkDestination("https://example.com/a b(c)?x=1&amp;"))
        .isEqualTo("https://example.com/a%20b%28c%29?x=1&amp;amp;");
  }

  private static String resource(String name) {
    try (InputStream in = DoclingDocumentExportTests.class.getResourceAsStream("/export/golden/" + name)) {
      if (in == null) {
        throw new IllegalArgumentException("Missing test resource: " + name);
      }

      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
    catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
