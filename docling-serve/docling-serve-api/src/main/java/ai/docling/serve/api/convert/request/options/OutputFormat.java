package ai.docling.serve.api.convert.request.options;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Document formats supported for output in Docling.
 */
public enum OutputFormat {

  @JsonProperty("dclx")
  DCLX,
  @JsonProperty("doctags")
  DOCTAGS,
  @JsonProperty("doclang")
  DOCLANG,
  @JsonProperty("html")
  HTML,
  @JsonProperty("html_split_page")
  HTML_SPLIT_PAGE,
  @JsonProperty("json")
  JSON,
  @JsonProperty("latex")
  LATEX,
  @JsonProperty("md")
  MARKDOWN,
  @JsonProperty("text")
  TEXT,
  @JsonProperty("vtt")
  VTT,
  @JsonProperty("yaml")
  YAML

}
