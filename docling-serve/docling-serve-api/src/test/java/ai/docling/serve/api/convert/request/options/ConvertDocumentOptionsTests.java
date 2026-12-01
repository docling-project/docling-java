package ai.docling.serve.api.convert.request.options;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ai.docling.serve.api.chunk.request.options.HybridChunkerOptions;

/**
 * Unit tests for {@link ConvertDocumentOptions}.
 */
class ConvertDocumentOptionsTests {
  @Test
  void convertDocumentOptionsIsImmutable() {
    List<InputFormat> fromFormats = new ArrayList<>(List.of(InputFormat.PDF));
    List<OutputFormat> toFormats = new ArrayList<>(List.of(OutputFormat.MARKDOWN));
    List<String> ocrLang = new ArrayList<>(List.of("en", "de"));

    ConvertDocumentOptions options = ConvertDocumentOptions.builder()
        .fromFormat(InputFormat.PDF)
        .toFormat(OutputFormat.MARKDOWN)
        .ocrLang(ocrLang)
        .build();

    assertThat(options.getFromFormats()).isEqualTo(fromFormats);
    assertThat(options.getToFormats()).isEqualTo(toFormats);
    assertThat(options.getOcrLang()).containsExactlyInAnyOrderElementsOf(ocrLang);

    fromFormats.add(InputFormat.DOCX);
    toFormats.add(OutputFormat.JSON);
    ocrLang.add("fr");

    assertThat(options.getFromFormats()).hasSize(1);
    assertThat(options.getFromFormats().get(0)).isEqualTo(InputFormat.PDF);
    assertThat(options.getToFormats()).hasSize(1);
    assertThat(options.getToFormats().get(0)).isEqualTo(OutputFormat.MARKDOWN);
    assertThat(options.getOcrLang()).hasSize(2);
    assertThat(options.getOcrLang()).containsExactly("en", "de");
  }

  @Test
  void convertDocumentOptionsWithHeadingHierarchy() {
    var hierarchyOptions = HeadingHierarchyOptions.builder()
        .useBookmarks(true)
        .useNumbering(false)
        .maxLevel(4)
        .bookmarkMatchThreshold(0.85)
        .build();

    var options = ConvertDocumentOptions.builder()
        .headingHierarchyOptions(hierarchyOptions)
        .build();

    assertThat(options)
        .extracting(
            ConvertDocumentOptions::doPdfHeadingHierarchy, ConvertDocumentOptions::getHeadingHierarchyOptions, o -> o.getHeadingHierarchyOptions().getUseBookmarks(), o -> o
                .getHeadingHierarchyOptions().getUseNumbering(), o -> o.getHeadingHierarchyOptions().getMaxLevel(), o -> o.getHeadingHierarchyOptions().getBookmarkMatchThreshold())
        .containsExactly(true, hierarchyOptions, true, false, 4, 0.85);
  }

  @Test
  void convertDocumentOptionsWithoutHeadingHierarchy() {
    var options = ConvertDocumentOptions.builder().build();

    assertThat(options)
        .satisfies(o -> assertThat(o.doPdfHeadingHierarchy()).isFalse())
        .satisfies(o -> assertThat(o.getHeadingHierarchyOptions()).isNull());
  }

  @Test
  void convertDocumentOptionsWithStagePresets() {
    var options = ConvertDocumentOptions.builder()
        .layoutPreset("docling_layout_default")
        .ocrPreset("tesseract")
        .tableStructurePreset("tableformer_v2")
        .pictureDescriptionPreset("granite_vision")
        .pictureClassificationPreset("document_figure_classifier_v2")
        .codeFormulaPreset("default")
        .chartExtractionPreset("granite_vision_v4")
        .vlmPipelinePreset("granite_docling")
        .build();

    assertThat(options)
        .extracting(
            ConvertDocumentOptions::getLayoutPreset, ConvertDocumentOptions::getOcrPreset, ConvertDocumentOptions::getTableStructurePreset, ConvertDocumentOptions::getPictureDescriptionPreset, ConvertDocumentOptions::getPictureClassificationPreset, ConvertDocumentOptions::getCodeFormulaPreset, ConvertDocumentOptions::getChartExtractionPreset, ConvertDocumentOptions::getVlmPipelinePreset)
        .containsExactly(
            "docling_layout_default", "tesseract", "tableformer_v2", "granite_vision", "document_figure_classifier_v2", "default", "granite_vision_v4", "granite_docling");
  }

  @Test
  void convertDocumentOptionsPresetsDefaultToNull() {
    var options = ConvertDocumentOptions.builder().build();

    assertThat(options)
        .extracting(
            ConvertDocumentOptions::getLayoutPreset, ConvertDocumentOptions::getOcrPreset, ConvertDocumentOptions::getTableStructurePreset, ConvertDocumentOptions::getPictureDescriptionPreset, ConvertDocumentOptions::getPictureClassificationPreset, ConvertDocumentOptions::getCodeFormulaPreset, ConvertDocumentOptions::getChartExtractionPreset, ConvertDocumentOptions::getVlmPipelinePreset)
        .containsOnlyNulls();
  }

  @Test
  void convertDocumentOptionsWithCustomConfigs() {
    var options = ConvertDocumentOptions.builder()
        .ocrCustomConfig(Map.of("kind", "tesseract", "lang", List.of("eng", "deu")))
        .layoutCustomConfigEntry("kind", "docling_layout_default")
        .layoutCustomConfigEntry("keep_empty_clusters", false)
        .tableStructureCustomConfig(Map.of("kind", "docling_tableformer", "mode", "fast"))
        .chartExtractionCustomConfig(Map.of("chart2csv", true))
        .build();

    assertThat(options.getOcrCustomConfig())
        .containsEntry("kind", "tesseract")
        .containsEntry("lang", List.of("eng", "deu"));
    assertThat(options.getLayoutCustomConfig())
        .hasSize(2)
        .containsEntry("kind", "docling_layout_default")
        .containsEntry("keep_empty_clusters", false);
    assertThat(options.getTableStructureCustomConfig())
        .containsEntry("kind", "docling_tableformer")
        .containsEntry("mode", "fast");
    assertThat(options.getChartExtractionCustomConfig())
        .containsEntry("chart2csv", true);
  }

  @Test
  void convertDocumentOptionsCustomConfigsAreImmutable() {
    Map<String, Object> ocrConfig = new HashMap<>(Map.of("kind", "easyocr"));

    var options = ConvertDocumentOptions.builder()
        .ocrCustomConfig(ocrConfig)
        .build();

    ocrConfig.put("use_gpu", true);

    assertThat(options.getOcrCustomConfig())
        .hasSize(1)
        .containsOnlyKeys("kind");
    assertThatThrownBy(() -> options.getOcrCustomConfig().put("use_gpu", true))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void convertDocumentOptionsWithStandaloneFlags() {
    var options = ConvertDocumentOptions.builder()
        .doChartExtraction(true)
        .includePageImages(true)
        .mdCompactTables(true)
        .build();

    assertThat(options)
        .extracting(
            ConvertDocumentOptions::getDoChartExtraction, ConvertDocumentOptions::getIncludePageImages, ConvertDocumentOptions::getMdCompactTables)
        .containsExactly(true, true, true);
  }

  @Test
  void convertDocumentOptionsStandaloneFlagsDefaultToNull() {
    var options = ConvertDocumentOptions.builder().build();

    assertThat(options)
        .extracting(
            ConvertDocumentOptions::getDoChartExtraction, ConvertDocumentOptions::getIncludePageImages, ConvertDocumentOptions::getMdCompactTables)
        .containsOnlyNulls();
  }

  @Test
  void convertDocumentOptionsToBuilderKeepsPresetsAndCustomConfigs() {
    var original = ConvertDocumentOptions.builder()
        .ocrPreset("easyocr")
        .layoutCustomConfigEntry("kind", "docling_layout_default")
        .doChartExtraction(true)
        .includePageImages(true)
        .mdCompactTables(true)
        .build();

    var rebuilt = original.toBuilder().build();

    assertThat(rebuilt)
        .extracting(
            ConvertDocumentOptions::getOcrPreset, ConvertDocumentOptions::getLayoutCustomConfig, ConvertDocumentOptions::getDoChartExtraction, ConvertDocumentOptions::getIncludePageImages, ConvertDocumentOptions::getMdCompactTables)
        .containsExactly("easyocr", Map.of("kind", "docling_layout_default"), true, true, true);
  }

  @Test
  void convertDocumentOptionsWithChunkingPreset() {
    var options = ConvertDocumentOptions.builder()
        .toFormat(OutputFormat.CHUNKS)
        .chunkingPreset("granite_embedding_278m")
        .build();

    assertThat(options)
        .extracting(ConvertDocumentOptions::getChunkingPreset, ConvertDocumentOptions::getChunkingOptions)
        .containsExactly("granite_embedding_278m", null);
    assertThat(options.getToFormats()).containsExactly(OutputFormat.CHUNKS);
  }

  @Test
  void convertDocumentOptionsWithChunkingOptions() {
    var chunkerOptions = HybridChunkerOptions.builder()
        .useMarkdownTables(true)
        .maxTokens(512)
        .build();

    var options = ConvertDocumentOptions.builder()
        .toFormat(OutputFormat.CHUNKS)
        .chunkingOptions(chunkerOptions)
        .build();

    assertThat(options)
        .extracting(ConvertDocumentOptions::getChunkingPreset, ConvertDocumentOptions::getChunkingOptions)
        .containsExactly(null, chunkerOptions);
  }

  @Test
  void convertDocumentOptionsChunkingDefaultsToNull() {
    var options = ConvertDocumentOptions.builder().build();

    assertThat(options)
        .extracting(ConvertDocumentOptions::getChunkingPreset, ConvertDocumentOptions::getChunkingOptions)
        .containsOnlyNulls();
  }

  @Test
  void convertDocumentOptionsToBuilderKeepsChunkingOptions() {
    var chunkerOptions = HybridChunkerOptions.builder().maxTokens(256).build();

    var original = ConvertDocumentOptions.builder()
        .toFormat(OutputFormat.CHUNKS)
        .chunkingOptions(chunkerOptions)
        .build();

    var rebuilt = original.toBuilder().build();

    assertThat(rebuilt)
        .extracting(ConvertDocumentOptions::getChunkingPreset, ConvertDocumentOptions::getChunkingOptions)
        .containsExactly(null, chunkerOptions);
  }

  @Test
  void convertDocumentOptionsToBuilderWithHeadingHierarchy() {
    var hierarchyOptions = HeadingHierarchyOptions.builder()
        .maxLevel(3)
        .build();

    var original = ConvertDocumentOptions.builder()
        .headingHierarchyOptions(hierarchyOptions)
        .build();

    var rebuilt = original.toBuilder().build();

    assertThat(rebuilt)
        .extracting(
            ConvertDocumentOptions::doPdfHeadingHierarchy, ConvertDocumentOptions::getHeadingHierarchyOptions, o -> o.getHeadingHierarchyOptions().getMaxLevel())
        .containsExactly(original.doPdfHeadingHierarchy(), original.getHeadingHierarchyOptions(), 3);
  }
}
