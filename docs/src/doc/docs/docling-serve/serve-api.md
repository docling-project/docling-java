# Docling Serve API

[![docling-serve-api version](https://img.shields.io/badge/docling--serve--api_v{{ gradle.project_version }}-orange)](https://docling-project.github.io/docling-java/{{ gradle.project_version }}/docling-serve/serve-api)

The `docling-serve-api` module defines the core, framework-agnostic Java API used to communicate
with a [Docling Serve](https://github.com/docling-project/docling-serve) backend. It provides the request/response model and the main `DoclingServeApi`
interface. You can use any implementation of this interface to talk to a running
[Docling Serve](https://github.com/docling-project/docling-serve) instance.

The base Java version is 17. Its only other required dependency is [SLF4J](https://www.slf4j.org/) (`slf4j-api`), and it is compatible with both Jackson [2.x](https://github.com/FasterXML/jackson) and [3.x](https://github.com/FasterXML/jackson/blob/main/jackson3/MIGRATING_TO_JACKSON_3.md).

If you need a ready-to-use HTTP implementation, see the reference client:
- Docling Serve Client: [`docling-serve-client`](serve-client.md)

## When to use this module

- You want a stable, typed Java model for Docling Serve requests/responses without committing to a
  specific HTTP stack.
- You plan to create your own client implementation (e.g., different HTTP lib, reactive runtime) but
  still rely on the shared API model.
- You want to write code that is portable across different client implementations.

## Installation

Add the API dependency to your project.

=== "Gradle"

    ``` kotlin
    dependencies {
      implementation("{{ gradle.project_groupId }}:{{ gradle.serve_api_artifactId }}:{{ gradle.project_version }}")
    }
    ```

=== "Maven"

    ``` xml
    <dependency>
      <groupId>{{ gradle.project_groupId }}</groupId>
      <artifactId>{{ gradle.serve_api_artifactId }}</artifactId>
      <version>{{ gradle.project_version }}</version>
    </dependency>
    ```

Note: The API module does not perform network I/O by itself. To call a live service, combine it with
an implementation such as [`docling-serve-client`](serve-client.md).

## GraalVM Native Image

The API JAR ships reflection metadata at
`META-INF/native-image/ai.docling/docling-serve-api/reflect-config.json`. It covers
request and response models, polymorphic sources and targets, enums, Lombok
builders (including inherited builders), and custom Jackson serializers and
deserializers. The transitive `docling-core` dependency supplies metadata for
`DoclingDocument` and its nested types.

GraalVM discovers these files automatically. Spring Boot native applications can
use the models without a custom `RuntimeHintsRegistrar`. Include your chosen
Jackson version as usual; the metadata supports Jackson 2 and Jackson 3 separately
and does not add either as a runtime dependency.

## Quick start

Below is a minimal example using the reference client to create an implementation of `DoclingServeApi`,
build a conversion request, and retrieve Markdown output. The request/response types all come from
`docling-serve-api`.

```java
import java.net.URI;
import ai.docling.serve.api.DoclingServeApi;
import ai.docling.serve.api.convert.request.ConvertDocumentRequest;
import ai.docling.serve.api.convert.request.options.ConvertDocumentOptions;
import ai.docling.serve.api.convert.request.options.OutputFormat;
import ai.docling.serve.api.convert.request.source.HttpSource;
import ai.docling.serve.api.convert.request.target.InBodyTarget;
import ai.docling.serve.api.convert.response.InBodyConvertDocumentResponse;

DoclingServeApi api = DoclingServeApi.builder()
    .baseUrl("http://localhost:8000") // your Docling Serve URL
    .logRequests() // log HTTP requests
    .logResponses() // log HTTP responses
    .prettyPrint() // pretty-print JSON requests/responses
    .apiKey("optionally your api key")
    .build();

ConvertDocumentRequest request = ConvertDocumentRequest.builder()
    .source(HttpSource.builder().url(URI.create("https://arxiv.org/pdf/2408.09869"))
        .build())
    .options(ConvertDocumentOptions.builder()
        .toFormat(OutputFormat.MARKDOWN) // request Markdown output
        .includeImages(true)
        .build())
    .target(InBodyTarget.builder().build()) // get results in the HTTP response body
    .build();

InBodyConvertDocumentResponse response = (InBodyConvertDocumentResponse) api.convertSource(request);
System.out.println(response.getDocument().getMarkdownContent());
```

## Core concepts

### The `DoclingServeApi` interface

Defined in `ai.docling.serve.api.DoclingServeApi`, this interface exposes many operations:

Any HTTP or non-HTTP implementation can implement this interface. The reference implementation is
provided by the `docling-serve-client` module.

### Extension Points

The `docling-serve-api` module uses the [Java Service Provider Interface](https://www.baeldung.com/java-spi) to define an extension point for creating instances of `DoclingServeApi`. An application (or downstream framework) can implement `ai.docling.serve.api.spi.DoclingServeApiProvider` and register it via the `META-INF/services/ai.docling.serve.api.spi.DoclingServeApiProvider` file, or with a `provides` clause in `module-info.java`.

`DoclingServeApi.builder()` collects the configuration into an immutable `DoclingServeApiConfig`, and `build()` hands it to the single available provider:

```java
public final class MyProvider implements DoclingServeApiProvider {
  @Override
  public DoclingServeApi create(DoclingServeApiConfig config) {
    return new MyDoclingServeApi(config);
  }
}
```

Because providers receive a configuration object rather than implementing a builder, new options can be added in later releases without breaking existing providers. The API they create reports its configuration through `DoclingServeApi.config()`.

This is exactly what the `docling-serve-client` module does to provide its implementation. See [`module-info.java`](https://github.com/docling-project/docling-java/blob/main/docling-serve/docling-serve-client/src/main/java/module-info.java) and [`DoclingServeClientProvider.java`](https://github.com/docling-project/docling-java/blob/main/docling-serve/docling-serve-client/src/main/java/ai/docling/serve/client/DoclingServeClientProvider.java).

#### Declaring unsupported options

A provider that cannot honor an option declares it in `unsupportedOptions()`, together with what should happen when a caller explicitly sets it:

- `IGNORE` — silently ignore the option.
- `WARN` — log a warning naming the option and the provider.
- `FAIL` — make `build()` throw an `UnsupportedConfigurationException`.

Options left at their default value are never reported. For example, a reactive implementation that manages its own threads can declare the async executor as meaningless for it:

```java
@Override
public Map<ConfigOption<?>, Unsupported> unsupportedOptions() {
  return Map.of(DoclingServeApiConfig.ASYNC_EXECUTOR, Unsupported.WARN);
}
```

Options absent from this map are assumed to be honored. Providers must not silently ignore the base URL, the API key or the timeouts.

#### Migrating from `DoclingServeApiBuilderFactory`

The previous SPI, `ai.docling.serve.api.spi.DoclingServeApiBuilderFactory`, is deprecated for removal. It is still used when no `DoclingServeApiProvider` is available, but options added after its deprecation (such as `asyncExecutor`) make `build()` fail through it. See [Migrating to `DoclingServeApiProvider`](serve-api-provider-migration.md) for a step-by-step guide.

### Requests: `ConvertDocumentRequest`

Create a request via the builder:

```java
ConvertDocumentRequest request = ConvertDocumentRequest.builder()
    .source(/* one of the supported sources */)
    .options(/* conversion options */)
    .target(/* optional delivery target */)
    .build();
```

Supported sources (`ai.docling.serve.api.convert.request.source`):
- `HttpSource` — fetch content from a URL (optional custom headers)
- `FileSource` — embed content as Base64 with a filename
- `S3Source` — fetch content from an S3 bucket

Targets (`ai.docling.serve.api.convert.request.target`):
- `InBodyTarget` — receive results directly in the API response body (default use case)
- `PresignedUrlTarget` — the service uploads each output artifact to its configured object storage and returns time-limited presigned download URLs (requires docling-serve v1.22.0+)
- `PutTarget` — the service uploads converted content via HTTP PUT to a specified URI
- `ZipTarget` — receive a zipped result
- `S3Target` — upload converted content to an S3 bucket

Options (`ai.docling.serve.api.convert.request.options.ConvertDocumentOptions`) let you control:
- Input/output formats (e.g., `fromFormats`, `toFormats`)
- OCR (e.g., `doOcr`, `forceOcr`, `ocrEngine`, `ocrLang`)
- PDF processing (e.g., `pdfBackend`)
- Tables (e.g., `tableMode`, `tableCellMatching`)
- PDF heading hierarchy inference (e.g., `headingHierarchyOptions`)
- Pipelines and page ranges (e.g., `pipeline`, `pageRange`)
- Timeouts and error behavior (e.g., `documentTimeout`, `abortOnError`)
- Enrichments (code/formula/picture), image handling, scaling, page break placeholder
- Chart extraction (e.g., `doChartExtraction`)
- Full-page images and compact markdown tables (e.g., `includePageImages`, `mdCompactTables`)
- Per-stage presets and custom configurations (see below)
- VLM pipeline hints

#### Per-stage presets and custom configurations

Each pipeline stage can be tuned either by naming a server-side *preset* or by supplying a *custom
configuration*. The two are mutually exclusive per stage — setting both makes Docling Serve reject
the request.

| Stage | Preset | Custom configuration |
|---|---|---|
| Layout | `layoutPreset` | `layoutCustomConfig` |
| OCR | `ocrPreset` | `ocrCustomConfig` |
| Table structure | `tableStructurePreset` | `tableStructureCustomConfig` |
| Picture description | `pictureDescriptionPreset` | `pictureDescriptionCustomConfig` |
| Picture classification | `pictureClassificationPreset` | `pictureClassificationCustomConfig` |
| Code & formula | `codeFormulaPreset` | `codeFormulaCustomConfig` |
| Chart extraction | `chartExtractionPreset` | `chartExtractionCustomConfig` |
| VLM pipeline | `vlmPipelinePreset` | `vlmPipelineCustomConfig` |

Presets are plain strings, because the available ids are determined by the Docling Serve deployment
rather than by this library. `"default"` selects the deployment-controlled default for a stage,
where the deployment registers one, and is usually the safest choice; `ocrPreset` additionally
accepts engine ids such as `"easyocr"`.

!!! warning
    Not every id in the server's OpenAPI `examples` is registered in every Docling Serve build, and
    that includes `"default"` — it is not guaranteed for every stage. On `v1.41.0`, for instance,
    `layoutPreset("docling_layout_default")` is rejected with `Unknown layout preset`, and
    `tableStructurePreset("tableformer_v2")` fails because its model weights are not bundled in the
    image. `ocrPreset("tesseract")` fails unless Tesseract has the requested OCR language installed.
    Check what your deployment registers before relying on any particular id.

A custom configuration is a `Map<String, Object>` and is an alternative to the stage's preset, not a
modifier applied on top of one. Its schema is stage-specific, and the eight stages split into two
groups:

| Group | Stages | Shape |
|---|---|---|
| Kind-selected | Layout, OCR, table structure, picture classification | A `kind` entry selects the implementation, and the remaining entries are that implementation's own settings |
| VLM-backed | Picture description, code & formula, chart extraction, VLM pipeline | `model_spec` and `engine_options` entries, plus any stage-specific flags — no `kind` |

Builders accept either the whole map or one entry at a time:

```java
ConvertDocumentOptions options = ConvertDocumentOptions.builder()
    .ocrPreset("easyocr")
    .layoutCustomConfigEntry("kind", "docling_layout_default")
    .layoutCustomConfigEntry("keep_empty_clusters", false)
    .tableStructureCustomConfig(Map.of("kind", "docling_tableformer", "mode", "fast"))
    .build();
```

A VLM-backed stage takes the model and the engine instead:

```java
ConvertDocumentOptions options = ConvertDocumentOptions.builder()
    .doChartExtraction(true)
    .chartExtractionCustomConfigEntry("model_spec", Map.of(
        "name", "Granite-Vision-4.1-4B",
        "default_repo_id", "ibm-granite/granite-vision-4.1-4b",
        "prompt", "<chart2csv>",
        "response_format", "plain text"))
    .chartExtractionCustomConfigEntry("engine_options", Map.of("engine_type", "api_lmstudio"))
    .chartExtractionCustomConfigEntry("chart2csv", true)
    .build();
```

!!! note
    The preset and custom-config options supersede `ocrEngine`, `pictureDescriptionLocal`,
    `pictureDescriptionApi` and the `vlmPipelineModel*` options, which Docling Serve marks as
    deprecated. These are annotated `@Deprecated` in `docling-java` too, so using one produces a
    compiler warning. They are not marked for removal: when they go depends on Docling Serve, not
    on this library. A deprecated option cannot be combined with the preset or custom config for
    the same stage.

Explore the `options` package for the full list of knobs you can turn.

### Responses: `InBodyConvertDocumentResponse`, `PreSignedUrlConvertDocumentResponse`, `PreSignedUrlConvertResponse`, `ZipArchiveConvertDocumentResponse`, and `DocumentResponse`
- `InBodyConvertDocumentResponse` contains the converted `document` (if any), `errors`, processing `status`,
    total `processing_time`, and detailed `timings` map.
- `PreSignedUrlConvertDocumentResponse` contains processing statistics - total `processing_time` and conversion metrics
  `num_converted`, `num_succeeded`, `num_partially_succeeded`, `num_failed`.
- `PreSignedUrlConvertResponse` is returned when using a `PresignedUrlTarget`. It contains per-document results in a
  `documents` list, where each `DocumentArtifactItem` carries the conversion `status`, any `errors`, and a list of
  `ArtifactRef` entries with presigned download URLs for each output format. It also includes the same aggregate
  conversion metrics as `PreSignedUrlConvertDocumentResponse`.
- `ZipArchiveConvertDocumentResponse` contains `file_name` and an input stream for the archive.
- `DocumentResponse` holds the actual content fields you requested, such as `md_content` (Markdown),
  `html_content`, `text_content`, and a `json_content` map. It also includes the `filename` and
  `doctags_content` when relevant.

#### Presigned URL target example

When using a `PresignedUrlTarget`, the response contains per-document artifact download links:

```java
import java.net.URI;
import ai.docling.serve.api.DoclingServeApi;
import ai.docling.serve.api.convert.request.ConvertDocumentRequest;
import ai.docling.serve.api.convert.request.source.HttpSource;
import ai.docling.serve.api.convert.request.target.PresignedUrlTarget;
import ai.docling.serve.api.convert.response.PreSignedUrlConvertResponse;

DoclingServeApi api = DoclingServeApi.builder()
    .baseUrl("http://localhost:8000")
    .build();

ConvertDocumentRequest request = ConvertDocumentRequest.builder()
    .source(HttpSource.builder().url(URI.create("https://arxiv.org/pdf/2408.09869")).build())
    .target(PresignedUrlTarget.builder().build())
    .build();

PreSignedUrlConvertResponse response = (PreSignedUrlConvertResponse) api.convertSource(request);
System.out.println("Converted: " + response.getNumSucceeded() + "/" + response.getNumConverted());

response.getDocuments().forEach(doc -> {
    System.out.println(doc.getFilename() + " -> " + doc.getStatus());
    doc.getArtifacts().forEach(artifact ->
        System.out.println("  " + artifact.getArtifactType() + ": " + artifact.getUri()));
});
```

## Health checks

You can ping the service to check readiness and basic status:

```java
import ai.docling.serve.api.health.HealthCheckResponse;

HealthCheckResponse health = api.health();
System.out.println("Service status: " + health.getStatus());
```

## Error handling

Conversion may succeed partially (e.g., some pages) while returning warnings or errors. Always inspect
`InBodyConvertDocumentResponse#getErrors()` and consider `status`:

```java
InBodyConvertDocumentResponse response = (InBodyConvertDocumentResponse) api.convertSource(request);

if (response.getErrors() != null && !response.getErrors().isEmpty()) {
  response.getErrors().forEach(err ->
      System.err.println("Component: " + err.getComponentType() + 
          ", Module: " + err.getModuleName() + 
          ", Message: " + err.getErrorMessage()));
}

if (response.getDocument() != null && response.getDocument().getMarkdownContent() != null) {
  // Use the output
}
```

The exact transport-level exceptions (e.g., timeouts, connectivity) depend on the client implementation
you use. The reference client throws standard Java exceptions for HTTP and I/O failures.

### Validation errors

In the case of a request validation error (i.e. `docling-serve` throws a `422` error), the docling-java API will throw an `ai.docling.serve.api.validation.ValidationException` which can be caught and inspected.
A `422` response that carries no validation details, such as one produced by a gateway or proxy in front of `docling-serve`, is reported as a `DoclingServeClientException`, like any other error response, so that the status code and the response body remain available.
This also covers a `422` body that cannot be read as JSON at all, such as an HTML or plain-text error page from a gateway: it is treated the same as a body with no validation details, not lost to a parse failure.

## Logging and builders

`DoclingServeApi.builder()` exposes `logRequests()` and `logResponses()` for simple diagnostics.
To create a modified copy of an existing API, start from its configuration:

```java
DoclingServeApi newApi = api.config()
    .toBuilder()
    .logRequests()
    .logResponses()
    .build();
```

## Version compatibility

The API is tested against all published versions of Docling Serve each week. Below are the latest run results:

{%
    include-markdown "includes/docling-serve/serve-compatibility.md"
    comments=false
    heading-offset=2
%}
