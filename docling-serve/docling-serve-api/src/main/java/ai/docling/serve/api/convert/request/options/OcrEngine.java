package ai.docling.serve.api.convert.request.options;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * OCR engines supported by Docling.
 *
 * @deprecated Only used by the deprecated {@code ConvertDocumentOptions.ocrEngine} option. Select the OCR engine with
 *             {@code ConvertDocumentOptions.ocrPreset} instead, which takes a preset id registered by the Docling Serve deployment.
 */
@Deprecated(since = "0.7.3")
public enum OcrEngine {

  @JsonProperty("auto")
  AUTO,
  @JsonProperty("easyocr")
  EASYOCR,
  @JsonProperty("ocrmac")
  OCRMAC,
  @JsonProperty("rapidocr")
  RAPIDOCR,
  @JsonProperty("tesserocr")
  TESSEROCR,
  @JsonProperty("tesseract")
  TESSERACT

}
