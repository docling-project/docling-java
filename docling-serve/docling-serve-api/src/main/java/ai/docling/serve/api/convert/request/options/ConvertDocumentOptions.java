package ai.docling.serve.api.convert.request.options;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;

import ai.docling.serve.api.chunk.request.options.ChunkerOptions;
import ai.docling.serve.api.serialization.DurationSerializationFormat;
import ai.docling.serve.api.serialization.Jackson2DurationSerializer;
import ai.docling.serve.api.serialization.Jackson3DurationSerializer;

/**
 * Options for configuring the document conversion process with Docling.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
@lombok.extern.jackson.Jacksonized
@lombok.Builder(toBuilder = true)
@lombok.Getter
@lombok.ToString
public class ConvertDocumentOptions {
  /**
   * Input format(s) to convert from. String or list of strings. Allowed values: docx, pptx, html, image, pdf, asciidoc, md, csv, xlsx, xml_uspto, xml_jats, mets_gbs, json_docling,
   * audio, vtt. Optional, defaults to all formats.
   */
  @JsonProperty("from_formats")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular
  private List<InputFormat> fromFormats;

  /**
   * Output format(s) to convert to. String or list of strings. Allowed values: md, json, html, html_split_page, text, doctags. Optional, defaults to Markdown.
   */
  @JsonProperty("to_formats")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular
  private List<OutputFormat> toFormats;

  /**
   * Image export mode for the document (in case of JSON, Markdown or HTML). Allowed values: placeholder, embedded, referenced. Optional, defaults to Embedded.
   */
  @JsonProperty("image_export_mode")
  @Nullable
  private ImageRefMode imageExportMode;

  /**
   * If enabled, the bitmap content will be processed using OCR. Boolean. Optional, defaults to true.
   */
  @JsonProperty("do_ocr")
  @Nullable
  private Boolean doOcr;

  /**
   * If enabled, replace existing text with OCR-generated text over content. Boolean. Optional, defaults to false.
   */
  @JsonProperty("force_ocr")
  @Nullable
  private Boolean forceOcr;

  /**
   * The OCR engine to use. String. Allowed values: auto, easyocr, ocrmac, rapidocr, tesserocr, tesseract. Optional, defaults to easyocr.
   *
   * <p>Docling Serve marks {@code ocr_engine} as deprecated and synchronizes it onto {@code ocr_preset} when
   * {@code ocr_preset} is not set.
   *
   * @deprecated Docling Serve deprecated {@code ocr_engine}. Use {@link #getOcrPreset()} instead.
   */
  @JsonProperty("ocr_engine")
  @Deprecated(since = "0.7.3")
  @Nullable
  private OcrEngine ocrEngine;

  /**
   * List of languages used by the OCR engine. Note that each OCR engine has different values for the language names. String or list of strings. Optional, defaults to empty.
   */
  @JsonProperty("ocr_lang")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular("ocrLang")
  private List<String> ocrLang;

  /**
   * Preset id for the OCR engine, for example {@code auto}, {@code easyocr} or {@code tesseract}. Optional, defaults to {@code auto} on the server. Mutually exclusive with
   * {@link #getOcrCustomConfig()}. The set of available presets is controlled by the Docling Serve deployment.
   */
  @JsonProperty("ocr_preset")
  @Nullable
  private String ocrPreset;

  /**
   * Custom configuration for the OCR engine, used to specify engine-specific options beyond {@link #getOcrLang()}. The {@code kind} entry selects the engine implementation, for
   * example {@code easyocr} or {@code tesseract}, and each engine kind has its own configuration schema. Mutually exclusive with {@link #getOcrPreset()}.
   */
  @JsonProperty("ocr_custom_config")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular("ocrCustomConfigEntry")
  private Map<String, Object> ocrCustomConfig;

  /**
   * The PDF backend to use. String. Allowed values: pypdfium2, dlparse_v1, dlparse_v2, dlparse_v4. Optional, defaults to dlparse_v4.
   */
  @JsonProperty("pdf_backend")
  @Nullable
  private PdfBackend pdfBackend;

  /**
   * Mode to use for table structure, String. Allowed values: fast, accurate. Optional, defaults to accurate.
   */
  @JsonProperty("table_mode")
  @Nullable
  private TableFormerMode tableMode;

  /**
   * If true, matches table cells predictions back to PDF cells. Can break table output if PDF cells are merged across table columns. If false, let table structure model define the
   * text cells, ignore PDF cells.
   */
  @JsonProperty("table_cell_matching")
  @Nullable
  private Boolean tableCellMatching;

  /**
   * Preset id for table structure detection. {@code default} selects the deployment-controlled default; the server schema also lists {@code tableformer_v1_accurate},
   * {@code tableformer_v1_fast} and {@code tableformer_v2} as examples, but those are not registered in every Docling Serve build. Mutually
   * exclusive with {@link #getTableStructureCustomConfig()}. The set of available presets is controlled by the Docling Serve deployment.
   */
  @JsonProperty("table_structure_preset")
  @Nullable
  private String tableStructurePreset;

  /**
   * Custom configuration for the table structure model. The {@code kind} entry selects the table structure implementation, for example {@code docling_tableformer}, and the
   * remaining entries are that implementation's options. When unset, the default kind with its preset configuration is used. Mutually exclusive with
   * {@link #getTableStructurePreset()}.
   */
  @JsonProperty("table_structure_custom_config")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular("tableStructureCustomConfigEntry")
  private Map<String, Object> tableStructureCustomConfig;

  /**
   * Preset id for layout detection. {@code default} selects the deployment-controlled default; the server schema also lists {@code docling_layout_default} as an example, but it
   * is not registered in every Docling Serve build. Mutually exclusive with {@link #getLayoutCustomConfig()}. The set of available presets is controlled by the Docling Serve
   * deployment.
   */
  @JsonProperty("layout_preset")
  @Nullable
  private String layoutPreset;

  /**
   * Custom configuration for the layout model. The {@code kind} entry selects the layout implementation, for example {@code docling_layout_default} or
   * {@code layout_object_detection}, and the remaining entries are that implementation's options. When unset, the default kind with its preset configuration is used. Mutually
   * exclusive with {@link #getLayoutPreset()}.
   */
  @JsonProperty("layout_custom_config")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular("layoutCustomConfigEntry")
  private Map<String, Object> layoutCustomConfig;

  /**
   * Choose the pipeline to process PDF or image files.
   */
  @JsonProperty("pipeline")
  @Nullable
  private ProcessingPipeline pipeline;

  /**
   * Only convert a range of pages. The page number starts at 1.
   */
  @JsonProperty("page_range")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular("pageRange")
  private List<Integer> pageRange;

  /**
   * The timeout for processing each document, in seconds.
   */
  @JsonProperty("document_timeout")
  @JsonSerialize(using = Jackson2DurationSerializer.class)
  @tools.jackson.databind.annotation.JsonSerialize(using = Jackson3DurationSerializer.class)
  @DurationSerializationFormat(ChronoUnit.SECONDS)
  @Nullable
  private Duration documentTimeout;

  /**
   * Abort on error if enabled. Boolean. Optional, defaults to false.
   */
  @JsonProperty("abort_on_error")
  @Nullable
  private Boolean abortOnError;

  /**
   * If enabled, the table structure will be extracted. Boolean. Optional, defaults to true.
   */
  @JsonProperty("do_table_structure")
  @Nullable
  private Boolean doTableStructure;

  /**
   * If enabled, picture element images are generated and included in the output. Boolean. Optional, defaults to true.
   */
  @JsonProperty("include_images")
  @Nullable
  private Boolean includeImages;

  /**
   * If enabled, full-page images are generated and included in the output. This is independent of {@link #getIncludeImages()}, which covers picture elements only. Boolean.
   * Optional, defaults to false.
   */
  @JsonProperty("include_page_images")
  @Nullable
  private Boolean includePageImages;

  /**
   * Scale factor for images. Float. Optional, defaults to 2.0.
   */
  @JsonProperty("images_scale")
  @Nullable
  private Double imagesScale;

  /**
   * Add this placeholder between pages in the markdown output.
   */
  @JsonProperty("md_page_break_placeholder")
  @Nullable
  private String mdPageBreakPlaceholder;

  /**
   * Whether to use a compact table format without column padding in the markdown output. When false (the default), tables use padded columns for better visual formatting. When
   * true, tables use minimal whitespace, which is better for large tables and downstream processing. Boolean. Optional, defaults to false.
   */
  @JsonProperty("md_compact_tables")
  @Nullable
  private Boolean mdCompactTables;

  /**
   * If enabled, perform OCR code enrichment. Boolean. Optional, defaults to false.
   */
  @JsonProperty("do_code_enrichment")
  @Nullable
  private Boolean doCodeEnrichment;

  /**
   * If enabled, perform formula OCR, return LaTeX code. Boolean. Optional, defaults to false.
   */
  @JsonProperty("do_formula_enrichment")
  @Nullable
  private Boolean doFormulaEnrichment;

  /**
   * Preset id for code and formula extraction, for example {@code default}. Mutually exclusive with {@link #getCodeFormulaCustomConfig()}. The set of available presets is
   * controlled by the Docling Serve deployment. Applies to {@link #getDoCodeEnrichment()} and {@link #getDoFormulaEnrichment()}.
   */
  @JsonProperty("code_formula_preset")
  @Nullable
  private String codeFormulaPreset;

  /**
   * Custom code and formula extraction configuration, including the model spec and engine options. Mutually exclusive with {@link #getCodeFormulaPreset()}.
   */
  @JsonProperty("code_formula_custom_config")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular("codeFormulaCustomConfigEntry")
  private Map<String, Object> codeFormulaCustomConfig;

  /**
   * If enabled, classify pictures in documents. Boolean. Optional, defaults to false.
   */
  @JsonProperty("do_picture_classification")
  @Nullable
  private Boolean doPictureClassification;

  /**
   * Preset id for picture classification, for example {@code default} or {@code document_figure_classifier_v2}. Mutually exclusive with
   * {@link #getPictureClassificationCustomConfig()}. The set of available presets is controlled by the Docling Serve deployment.
   */
  @JsonProperty("picture_classification_preset")
  @Nullable
  private String pictureClassificationPreset;

  /**
   * Custom configuration for picture classification. The {@code kind} entry selects the classifier implementation, for example {@code document_picture_classifier}. Mutually
   * exclusive with {@link #getPictureClassificationPreset()}.
   */
  @JsonProperty("picture_classification_custom_config")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular("pictureClassificationCustomConfigEntry")
  private Map<String, Object> pictureClassificationCustomConfig;

  /**
   * If enabled, extract numeric data from charts. Boolean. Optional, defaults to false.
   */
  @JsonProperty("do_chart_extraction")
  @Nullable
  private Boolean doChartExtraction;

  /**
   * Preset id for chart extraction. Use {@code default} for the deployment-controlled default, or a specific preset such as {@code granite_vision_v4} or {@code granite_vision}.
   * Mutually exclusive with {@link #getChartExtractionCustomConfig()}.
   */
  @JsonProperty("chart_extraction_preset")
  @Nullable
  private String chartExtractionPreset;

  /**
   * Custom chart extraction configuration, including the model spec and engine options. Entries are {@code model_spec}, {@code engine_options} and the optional output flags
   * {@code chart2csv}, {@code chart2summary} and {@code chart2code}. Only available if the Docling Serve deployment allows custom configurations. Mutually exclusive with
   * {@link #getChartExtractionPreset()}.
   */
  @JsonProperty("chart_extraction_custom_config")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular("chartExtractionCustomConfigEntry")
  private Map<String, Object> chartExtractionCustomConfig;

  /**
   * If enabled, describe pictures in documents. Boolean. Optional, defaults to false.
   */
  @JsonProperty("do_picture_description")
  @Nullable
  private Boolean doPictureDescription;

  /**
   * Minimum percentage of the area for a picture to be processed with the models.
   */
  @JsonProperty("picture_description_area_threshold")
  @Nullable
  private Double pictureDescriptionAreaThreshold;

  /**
   * Options for running a local vision-language model in the picture description. The parameters refer to a model hosted on Hugging Face. This parameter is mutually exclusive with
   * picture_description_api.
   *
   * <p>Docling Serve marks {@code picture_description_local} as deprecated. The replacements cannot be combined with this option.
   *
   * @deprecated Docling Serve deprecated {@code picture_description_local}. Use {@link #getPictureDescriptionPreset()} or {@link #getPictureDescriptionCustomConfig()} instead.
   */
  @JsonProperty("picture_description_local")
  @Deprecated(since = "0.7.3")
  @Nullable
  private PictureDescriptionLocal pictureDescriptionLocal;

  /**
   * API details for using a vision-language model in the picture description. This parameter is mutually exclusive with picture_description_local.
   *
   * <p>Docling Serve marks {@code picture_description_api} as deprecated. The replacements cannot be combined with this option.
   *
   * @deprecated Docling Serve deprecated {@code picture_description_api}. Use {@link #getPictureDescriptionPreset()} or {@link #getPictureDescriptionCustomConfig()} instead.
   */
  @JsonProperty("picture_description_api")
  @Deprecated(since = "0.7.3")
  @Nullable
  private PictureDescriptionApi pictureDescriptionApi;

  /**
   * Preset id for picture description, for example {@code default}, {@code smolvlm} or {@code granite_vision}. Mutually exclusive with
   * {@link #getPictureDescriptionCustomConfig()}, and cannot be combined with the deprecated {@link #getPictureDescriptionLocal()} or {@link #getPictureDescriptionApi()}.
   */
  @JsonProperty("picture_description_preset")
  @Nullable
  private String pictureDescriptionPreset;

  /**
   * Custom picture description configuration, including the model spec and engine options. Mutually exclusive with {@link #getPictureDescriptionPreset()}, and cannot be combined
   * with the deprecated {@link #getPictureDescriptionLocal()} or {@link #getPictureDescriptionApi()}.
   */
  @JsonProperty("picture_description_custom_config")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular("pictureDescriptionCustomConfigEntry")
  private Map<String, Object> pictureDescriptionCustomConfig;

  /**
   * Preset of local and API models for the vlm pipeline. This parameter is mutually exclusive with vlm_pipeline_model_local and vlm_pipeline_model_api. Use the other options for
   * more parameters.
   *
   * <p>Docling Serve marks {@code vlm_pipeline_model} as deprecated. The replacements cannot be combined with this option.
   *
   * @deprecated Docling Serve deprecated {@code vlm_pipeline_model}. Use {@link #getVlmPipelinePreset()} or {@link #getVlmPipelineCustomConfig()} instead.
   */
  @JsonProperty("vlm_pipeline_model")
  @Deprecated(since = "0.7.3")
  @Nullable
  private VlmModelType vlmPipelineModel;

  /**
   * Options for running a local vision-language model for the vlm pipeline. The parameters refer to a model hosted on Hugging Face. This parameter is mutually exclusive with
   * vlm_pipeline_model_api and vlm_pipeline_model.
   *
   * <p>Docling Serve marks {@code vlm_pipeline_model_local} as deprecated. The replacements cannot be combined with this option.
   *
   * @deprecated Docling Serve deprecated {@code vlm_pipeline_model_local}. Use {@link #getVlmPipelinePreset()} or {@link #getVlmPipelineCustomConfig()} instead.
   */
  @JsonProperty("vlm_pipeline_model_local")
  @Deprecated(since = "0.7.3")
  @Nullable
  private VlmModelLocal vlmPipelineModelLocal;

  /**
   * API details for using a vision-language model for the vlm pipeline. This parameter is mutually exclusive with vlm_pipeline_model_local and vlm_pipeline_model.
   *
   * <p>Docling Serve marks {@code vlm_pipeline_model_api} as deprecated. The replacements cannot be combined with this option.
   *
   * @deprecated Docling Serve deprecated {@code vlm_pipeline_model_api}. Use {@link #getVlmPipelinePreset()} or {@link #getVlmPipelineCustomConfig()} instead.
   */
  @JsonProperty("vlm_pipeline_model_api")
  @Deprecated(since = "0.7.3")
  @Nullable
  private VlmModelApi vlmPipelineModelApi;

  /**
   * Preset id for the VLM pipeline, for example {@code default} or {@code granite_docling}. Use {@code default} for the stable, deployment-controlled configuration. Mutually
   * exclusive with {@link #getVlmPipelineCustomConfig()}, and cannot be combined with the deprecated {@code vlmPipelineModel*} options.
   */
  @JsonProperty("vlm_pipeline_preset")
  @Nullable
  private String vlmPipelinePreset;

  /**
   * Custom VLM pipeline configuration. Must include the {@code model_spec} and {@code engine_options} entries. Only available if the Docling Serve deployment allows custom
   * configurations. Mutually exclusive with {@link #getVlmPipelinePreset()}, and cannot be combined with the deprecated {@code vlmPipelineModel*} options.
   */
  @JsonProperty("vlm_pipeline_custom_config")
  @JsonSetter(nulls = Nulls.AS_EMPTY)
  @lombok.Singular("vlmPipelineCustomConfigEntry")
  private Map<String, Object> vlmPipelineCustomConfig;

  /**
   * Preset id for the chunker, for example {@code granite_embedding_278m}, registered by the Docling Serve deployment's chunker manager. This is a deployment-specific identifier,
   * not the {@code chunker} discriminator used by {@link ai.docling.serve.api.chunk.request.options.ChunkerOptions} (e.g. {@code hybrid}/{@code hierarchical}). Mutually exclusive
   * with {@link #getChunkingOptions()}. Only takes effect when {@link #getToFormats()} includes {@link OutputFormat#CHUNKS}, and only with a presigned target or a target that
   * produces a ZIP archive (a {@link ai.docling.serve.api.convert.request.target.ZipTarget}, or multiple source documents with an
   * {@link ai.docling.serve.api.convert.request.target.InBodyTarget}) — Docling Serve silently omits chunk output when chunking is requested with a single-document in-body
   * target.
   */
  @JsonProperty("chunking_preset")
  @Nullable
  private String chunkingPreset;

  /**
   * Chunker configuration for convert-side chunking, performed in the same pass as the conversion. Mutually exclusive with {@link #getChunkingPreset()}. Only takes effect when
   * {@link #getToFormats()} includes {@link OutputFormat#CHUNKS}, and only with a presigned target or a target that produces a ZIP archive (a
   * {@link ai.docling.serve.api.convert.request.target.ZipTarget}, or multiple source documents with an {@link ai.docling.serve.api.convert.request.target.InBodyTarget}) —
   * Docling Serve silently omits chunk output when chunking is requested with a single-document in-body target.
   */
  @JsonProperty("chunking_options")
  @Nullable
  private ChunkerOptions chunkingOptions;

  /**
   * Whether heading hierarchy inference is enabled. Derived from {@link #getHeadingHierarchyOptions()}
   * — {@code true} when options are present, {@code false} otherwise.
   */
  @JsonProperty("do_pdf_heading_hierarchy")
  public boolean doPdfHeadingHierarchy() {
    return headingHierarchyOptions != null;
  }

  /**
   * Options for inferring PDF section-header levels (H1–H6) from bookmarks, numbering and style.
   * Setting this enables heading hierarchy inference; leave it unset to keep all headings at
   * level 1. Use the defaults ({@code HeadingHierarchyOptions.builder().build()}) to enable it
   * without any fine-tuning.
   */
  @JsonProperty("pdf_heading_hierarchy_options")
  @Nullable
  private HeadingHierarchyOptions headingHierarchyOptions;

  @JsonIgnoreProperties("do_pdf_heading_hierarchy")
  public static class Builder {
  }
}
