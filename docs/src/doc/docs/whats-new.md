# What's New in Docling Java

Docling Java {{ gradle.project_version }} includes important breaking changes, along with new features, enhancements, and bug fixes. This page includes the highlights of the release, but you can also check out the full [release notes](https://github.com/docling-project/docling-java/releases) for more details about each change.

## General

### {{ gradle.project_version }}

* **Code languages in Markdown** — [`DoclingDocument.toMarkdown()`](core.md#exporting-to-markdown-and-plain-text) now includes the lowercase language on fenced code blocks when known. Inline code and plain text are unchanged.
* **Weekly model parity report** — Contributors can [compare the Java document model with the pinned Python schema](testing.md#java-model-parity-with-docling-core). The weekly workflow tracks differences in a GitHub issue. Ordinary builds stay independent of the check.
* **Typed labels on all document items in `docling-core`** — **Breaking:** `PictureItem`, `TableItem`, `KeyValueItem` and `FormItem` now type `label` as `DocItemLabel` instead of `String`, like Python docling-core does. `getLabel()` returns a `DocItemLabel`, and the builders take one: `PictureItem.builder().label(DocItemLabel.CHART)` replaces `.label("chart")`. A JSON label that is not a `DocItemLabel` is rejected, as it is for text items.
* **`DocItem.getLabel()` is never `null`** — Every document item type now has a default label, such as `title` for `TitleItem`, `text` for `TextItem`, `picture` for `PictureItem` and `field_item` for `FieldItem`, so an item built without a label has its default label, and `.label(null)` on a builder throws `IllegalArgumentException`. A picture, track, table, key-value item, form, field region or field item that is read from JSON without a label gets its default label, as in Python, and writes it when it is serialized. Text items still need their label in the JSON, because it is their type id. This is more lenient than Python in two ways: an explicit `"label": null` is also read as the default label, where Python rejects it, and these items accept any `DocItemLabel`, where Python only allows `picture` or `chart` for a picture and `table` or `document_index` for a table. For example, `{"label": "table"}` is a valid `PictureItem` here, but not in Python.
* **Class inheritance for meta and group types in `docling-core`** — **Breaking:** `PictureMeta` now extends `FloatingMeta`, which extends `BaseMeta`, like in Python docling-core, and `GroupItem` has the subclasses `ListGroup` and `InlineGroup`. Groups labeled `list` and `inline` are read as these subclasses, and the JSON is unchanged. The `ListGroup` and `InlineGroup` builders, including `toBuilder()`, start with their own label and throw `IllegalArgumentException` for any other label, while `GroupItem.builder()` takes any label and builds a plain `GroupItem`. To keep the JSON as it is, two kinds of groups are read differently from Python docling-core 2.108.0: a group labeled `ordered_list` stays a plain `GroupItem` labeled `ordered_list`, and a group without a label stays a plain `GroupItem` without a label, where Python reads both as a `ListGroup` labeled `list`. These classes now use Lombok's `@SuperBuilder`, so their builders are generic types (`BaseMeta.Builder<?, ?>` instead of `BaseMeta.Builder`), and a raw or non-generic reference to a builder type needs to change. `GroupItem` is now `sealed` and permits only these two subclasses, instead of being `final`.
* **`DocItem.labelName()`, `NodeMeta` and `FloatingNodeMeta` are removed** — **Breaking:** these were added in 0.7.4, and the typed labels and the meta classes above replace them:
    * `DocItem.labelName()` → `DocItem.getLabel()`
    * `NodeMeta` → `BaseMeta`, which `NodeItem.getMeta()` now returns
    * `FloatingNodeMeta` → `FloatingMeta`, which `FloatingItem.getMeta()` now returns

* **Unicode width tables are generated at build time** — The tables that `DoclingDocument.toMarkdown()` uses to align table columns like Python's `wcwidth` are no longer pasted into `WcWidth`. The build generates them, and the differential test corpus, from the `wcwidth` version locked by the pinned Docling Serve image, so a Docling Serve bump regenerates both and reruns the tests. This changes nothing for users of the library. Contributors building `docling-core` need network access on the first build (a pinned `uv` and a managed CPython are downloaded and cached), but no installed Python.

### 0.7.4

* **Media tracks** — `DoclingDocument.getTracks()` exposes media transcripts. Markdown export includes track captions, a placeholder for the cover image when present, and child cues. Plain text includes the captions and cues.
* **Export a `DoclingDocument` to Markdown and plain text** — `DoclingDocument.toMarkdown()` and `DoclingDocument.toText()` export a document the way `export_to_markdown()` and `export_to_text()` of Python docling-core 2.108.0 do with their default options. The result is computed on the first call and cached. See [Exporting to Markdown and plain text](core.md#exporting-to-markdown-and-plain-text).
* **Common node interfaces in `docling-core`** — The nodes of a `DoclingDocument` now share interfaces that mirror the class hierarchy of Python docling-core. `NodeItem`, `DocItem` and `FloatingItem` mirror the Python classes of the same names, and `NodeMeta` and `FloatingNodeMeta` mirror Python's `BaseMeta` and `FloatingMeta`. `NodeItem` is implemented by `GroupItem` and every document item. `DocItem` adds `prov`, `source`, `comments` and the label through `labelName()`. `FloatingItem` adds `captions`, `references`, `footnotes` and `image`, and is implemented by `TrackItem`, `PictureItem`, `TableItem`, `KeyValueItem`, `FormItem` and `CodeItem`. The meta classes implement `NodeMeta` or `FloatingNodeMeta`. The getters already existed, so the JSON is unchanged. `GroupItem`, `PictureItem`, `TableItem`, `KeyValueItem`, `FormItem`, `FieldRegionItem` and `FieldItem` are now `final`, like the text items already were. This is technically source-incompatible for anyone who subclassed them, which the builders and the JSON deserialization never supported. See [Walking a document](core.md#walking-a-document).
* **`DoclingDocument` keeps required empty strings when it is serialized** — Serializing a `DoclingDocument` used to drop the `text` and `orig` fields when they were empty strings, such as `"text": ""` on a formula converted without formula enrichment, or on a list item that only introduces a nested list. These fields are required by the [`DoclingDocument` JSON schema](https://github.com/docling-project/docling-core/tree/main/docs/schemas), so a document written back to JSON failed validation and could not be chunked. The required `text` and `orig` fields are now always written, even when empty. Empty lists are still left out.
* **Map the structured `failure` field of the task status response** — `TaskStatusPollResponse` now exposes `failure`, a new `TaskFailureInfo` with `category` (`FailureCategory`), `message`, `retryable`, `phase` (`FailurePhase`), and `details`. This is populated only by Docling Serve deployments using the Ray orchestrator (v1.25.0+); other orchestrators continue to report only `errorMessage`. `FailureCategory` and `FailurePhase` are extensible upstream, so an unrecognized value deserializes to `UNKNOWN` instead of failing, when using the default JSON mappers in `docling-serve-client`; a consumer supplying its own Jackson 2 or Jackson 3 mapper must enable the equivalent "read unknown enum as default" feature to get the same behavior.
* **`ErrorItem` gains `category` and `pageNo`** — `ErrorItem` now maps the upstream `category` (`FailureCategory`) and `page_no` fields, matching `ErrorItem.category`/`page_no` added upstream.
* **`TaskStatusMetadata` gains `numPartiallySucceeded`** — `TaskStatusMetadata` now maps the upstream `num_partially_succeeded` field.

### 0.5.2

* **New `docling-bom` module** — A Maven BOM (`ai.docling:docling-bom`) is now published, allowing consumers to align all Docling Java module versions with a single import.
* **Codecov configuration fixes** — Fixed module path mappings, ignore rules, and added per-Java-version coverage flags for accurate coverage reporting across all modules.

### 0.5.1

* Include `furniture` field in `DoclingDocument`.
* CycloneDX SBOM artifacts are now published alongside each module.

### 0.1.5

* New `docling-core` module with `DoclingDocument` API mirroring the [docling-core](https://github.com/docling-project/docling-core) Python library's document representation model.

## Docling Serve

### {{ gradle.project_version }}

* **Docling Serve v1.42.0** — The new default Testcontainers image rejects `tableStructurePreset("default")` with HTTP 422. Omit the [table structure preset](docling-serve/serve-api.md#per-stage-presets-and-custom-configurations) to use the server default or specify `"tableformer_v1_accurate"` explicitly.
* **Breaking change for Docling Serve providers and callers.** Version 0.8.0 removes `DoclingServeApiBuilderFactory`, `DoclingServeApi.DoclingApiBuilder`, `DoclingServeApi.toBuilder()`, and `DoclingServeClientBuilderFactory`. Register a `DoclingServeApiProvider` to supply an implementation. Use `api.config().toBuilder()` to copy shared settings or a concrete Jackson client's `toBuilder()` to retain its mapper settings and redirect policy. Replace `DoclingServeClientBuilderFactory.newBuilder()` with `DoclingServeClient.builder()`. See the [provider migration guide](docling-serve/serve-api-provider-migration.md).
* **The default Docling Serve image is generated from one pinned tag** — The tag is now `doclingServeTag` in the root `gradle.properties`, and `DoclingServeContainerConfig.DOCLING_IMAGE_VERSION` and `DOCLING_IMAGE` are generated from it at build time. They stay compile-time constants, so annotations can still use them. The weekly version tests update the tag, the Python versions (`doclingServePythonVersion` from the tag's `.python-version`, and `pythonVersion`, the newest patch of it that the pinned `uv` can download on every supported platform) and the locked versions of a configurable list of Python packages from that tag's `uv.lock`, in one pull request. `verifyDoclingServeVersions` reports a stale or missing value, and also runs on pull requests that change the `uv` version. This is a change to how the project is built, not to the API.

### 0.7.x

* Batch conversion requests now reject a missing target when `build()` is called. Set the target before building a `BatchConvertDocumentRequest`.
* **Breaking change for explicit type references.** Removed the six nested request classes named `<RequestName>Builder`, including `DocumentRequest.DocumentRequestBuilder`. Use the nested `Builder<?, ?>` type when declaring a request builder, or use `var` with a concrete request's `builder()` or `toBuilder()`. When reading request JSON, specify the concrete request class.

* **`OutputFormat` gains `YAML`, `VTT`, `DOCLANG`, `DCLX` and `LATEX`** — These were missing from the enum, so Docling Serve rejected `toFormats`/`toFormat` requests for them even though the server supports them. `DocumentResponse` also gains a `doclangContent` accessor, mirroring `doctagsContent`/`htmlContent`/etc., since Docling Serve returns `doclang_content` inline the same way it does for the existing formats. `DCLX` has no inline content field but is exported as a file, reachable through file-based targets such as a zip archive or a presigned URL. `YAML`, `VTT`, and `LATEX` are accepted by the server's request validation but currently have no implemented export at all, inline or file — requesting them succeeds but produces nothing for those formats.
* **Convert-side chunking** — Docling Serve can chunk a document in the same pass as the conversion, instead of converting and then sending the result to `/chunk`. `OutputFormat` gains `CHUNKS`, which must be included in `toFormats`/`toFormat` to activate it, and `ConvertDocumentOptions` gains `chunkingPreset` (`String`, a deployment-registered preset id such as `granite_embedding_278m`) and `chunkingOptions` (the existing `ChunkerOptions` used by the `/chunk` endpoint), mutually exclusive, configuring the chunker. With a presigned target, the chunks file comes back as a `chunks` artifact on a `DocumentArtifactItem`, which required adding `ArtifactType.CHUNKS`. With a target that produces a ZIP archive (a `ZipTarget`, or multiple source documents with an `InBodyTarget`), the chunks come back as a `*.chunks.jsonl` file alongside the other per-document output files inside the archive. Docling Serve silently omits chunk output when `chunks` is requested together with a single-document in-body target, so this option has no effect in that one case.
* **`docling-testcontainers` default image bumped to `v1.41.0`** — `DoclingServeContainerConfig.DOCLING_IMAGE` now pins `ghcr.io/docling-project/docling-serve:v1.41.0` (previously `v1.35.0`). `ConvertDocumentOptions` is unchanged across this range, but one behavioral difference will show up for consumers relying on the previous default: a single-file conversion with `ZipTarget` now names the archive after the source file (e.g. `2408.09869.zip`) instead of the generic `converted_docs.zip`; multi-file conversions are unaffected. Preset registration remains image-specific — see the warning in [Per-stage presets and custom configurations](docling-serve/serve-api.md#per-stage-presets-and-custom-configurations).
* **Per-stage presets and custom configurations on `ConvertDocumentOptions`** — Eight pipeline stages (layout, OCR, table structure, picture description, picture classification, code & formula, chart extraction and the VLM pipeline) can now be tuned from Java, each through a `<stage>Preset` string or a `<stage>CustomConfig` map, for example `ocrPreset("easyocr")` or `layoutCustomConfigEntry("kind", "docling_layout_default")`. Presets are plain strings because the available ids are set by the Docling Serve deployment, so not even `"default"` is registered for every stage on every image. A custom config is a `Map<String, Object>` with a stage-specific schema, in one of two shapes: the kind-selected stages (layout, OCR, table structure, picture classification) pick an implementation through a `kind` entry, while the VLM-backed stages (picture description, code & formula, chart extraction, VLM pipeline) take `model_spec` and `engine_options` entries instead. The preset and the custom config are mutually exclusive per stage — a custom config replaces the preset rather than overriding it. These supersede `ocrEngine`, `pictureDescriptionLocal`, `pictureDescriptionApi` and the `vlmPipelineModel*` options, which Docling Serve marks as deprecated.
* **The options Docling Serve deprecates are now `@Deprecated` in Java** — `ocrEngine`, `pictureDescriptionLocal`, `pictureDescriptionApi`, `vlmPipelineModel`, `vlmPipelineModelLocal` and `vlmPipelineModelApi` carry `@Deprecated(since = "0.7.3")`, which Lombok copies onto both the getter and the builder setter, so setting one produces a compiler warning pointing at the preset or custom-config replacement. They are deliberately **not** marked `forRemoval`: these options still work, and when they are removed is Docling Serve's decision rather than this library's. The four types that are only reachable through those options — `OcrEngine`, `VlmModelType`, `PictureDescriptionLocal` and `PictureDescriptionApi` — are marked `@Deprecated` as well, so the warning also appears at `PictureDescriptionApi.builder()` rather than only at the setter.
* **New `doChartExtraction`, `includePageImages` and `mdCompactTables` options** — `doChartExtraction` extracts numeric data from charts, which had no workaround before. `includePageImages` generates full-page images, independently of `includeImages`, which covers picture elements only. `mdCompactTables` emits markdown tables without column padding, which is better for large tables and downstream processing. All three default to `false` on the server.
* **New `bearerToken` option** — `DoclingServeApi.builder().bearerToken(token)` sends `Authorization: Bearer <token>` on every request, for a `docling-serve` behind a proxy that authenticates on bearer tokens, such as the [`oauth-proxy` deployment](https://github.com/docling-project/docling-serve/blob/main/docs/deployment.md#secure-deployment-with-oauth-proxy). It is independent of `apiKey` (sent as `X-Api-Key`), so both can be set. The token is masked when request logging is enabled. Legacy `DoclingServeApiBuilderFactory` implementations don't support it and fail if it is set.
* **A failed async task reports the reason given by Docling Serve** — When an async conversion or chunking task failed, the exception only showed the task metadata, which holds document counts, so the cause of the failure was lost. `TaskStatusPollResponse` now has an `errorMessage` field, mapped from the `error_message` that Docling Serve returns, and the exception message includes it when it is present. How much detail that message carries depends on the server's error-sanitization setting: by default Docling Serve reports a generic `Internal processing error.` for most infrastructure failures, and the underlying exception text only when it is started with `DOCLING_SERVE_DEBUG_ERROR_DETAILS=true`.
* **New `HeadingHierarchyOptions` and `headingHierarchyOptions` on `ConvertDocumentOptions`** — When set, `headingHierarchyOptions` enables PDF section-header level inference from bookmarks, outline numbering and visual style. The helper getter `doPdfHeadingHierarchy()` is derived from the presence of these options (returns `true` when non-null, `false` otherwise), so callers only need to pass the options to enable hierarchy inference. The options class covers all docling-serve fields (`useBookmarks`, `useNumbering`, `useStyle`, `useFontStyle`, `styleSizeTolerance`, `numberingSchemes`, `maxLevel`, `bookmarkMatchThreshold`).
* **Breaking: new `DoclingServeApiProvider` SPI** — Implementations are now provided through `ai.docling.serve.api.spi.DoclingServeApiProvider`, which receives an immutable `DoclingServeApiConfig`, so new options can be added without breaking implementations. A provider can declare the options it doesn't honor via `unsupportedOptions()`, to have them ignored, logged or rejected when a caller sets them. `DoclingServeApi` has a new abstract `config()` method. `DoclingServeApiBuilderFactory`, `DoclingServeApi.DoclingApiBuilder` and `DoclingServeApi.toBuilder()` are deprecated for removal; legacy factories are still used when no provider is found. `docling-serve-api` now depends on `slf4j-api`. See [Migrating to `DoclingServeApiProvider`](docling-serve/serve-api-provider-migration.md).
* **Breaking: `DoclingServeApi.builder()` returns a `DoclingServeApiBuilder`** — It used to return the builder of the implementation through a generic `<T, B> B` return type. Fluent chains and `var` declarations are unaffected, but code declaring the builder type must be updated. Client-specific settings such as `httpClientBuilder` are available from `DoclingServeClient.builder()`, which detects the version of Jackson the same way, and the JSON mapper from `DoclingServeJackson3Client.builder()` / `DoclingServeJackson2Client.builder()`, which are now public. An API can be copied with `api.config().toBuilder()`.
* **`DoclingServeClientBuilderFactory` is deprecated** — Use `DoclingServeApi.builder()` for the options shared by every implementation, or the new `DoclingServeClient.builder()` for client-specific settings: it returns the same builder as `DoclingServeClientBuilderFactory.newBuilder()`. The factory will be removed in a future release.
* **`toBuilder()` of the reference client keeps the timeouts and the redirect policy** — Copying a `DoclingServeJackson2Client` or `DoclingServeJackson3Client` with `toBuilder()` used to reset `connectTimeout` and `readTimeout` to their defaults, and stop following redirects. The copy now keeps them. Other `HttpClient` settings, such as a proxy or an SSL context, are still not copied.
* **The builders of the reference client validate values when they are set** — Setting an invalid value on the builder of `DoclingServeJackson2Client` or `DoclingServeJackson3Client`, such as `connectTimeout(Duration.ZERO)` or `httpClientBuilder(null)`, now throws an `IllegalArgumentException` from the setter instead of from `build()`. The builders also gain `config(DoclingServeApiConfig)`, which applies a whole configuration at once, and `config()` on the reference client now reports only the options that were explicitly set.
* **Custom `Executor` for async operations** — The async methods (`convertSourceAsync`, `convertSourceBatchAsync`, `convertFilesAsync`, `chunkSourceWith*ChunkerAsync`, ...) used to run on `CompletableFuture`'s default executor (usually `ForkJoinPool.commonPool()`). A new `asyncExecutor(Executor)` builder method lets you run them (task submission, status polling and result retrieval) on your own executor instead, e.g. a virtual-thread executor or one managed by your framework. When not set, the behavior is unchanged. The client never shuts the executor down.
* **Logging a response that is not JSON no longer hides the error** — With both `logResponses()` and `prettyPrint()` enabled, a response body that is not JSON, such as an error page from a gateway or proxy in front of `docling-serve`, made the client fail with a raw Jackson exception while it was logging the response, so the status code and body were lost. The body is now logged as it is, and the request reports the usual `DoclingServeClientException`. The `readValue(String, Class)` method that subclasses of `DoclingServeClient` implement must now throw the new `JsonReadException`, with the failure of the JSON library as its cause, when the text is not valid JSON or does not match the expected type.
* **A `422` response without validation details is a `DoclingServeClientException`** — A `422` response whose body is a JSON object without any validation details, such as `{}`, `{"detail": []}` or an error object from a gateway or proxy in front of `docling-serve`, used to throw a `ValidationException` with an empty `ValidationError` and a blank message. It now throws a `DoclingServeClientException` with the status code and the response body, like any other error response. Only a `422` response that carries validation details throws a `ValidationException`.
* **A `422` response whose body is not JSON at all no longer loses its status code and body** — A `422` from something other than `docling-serve`, such as a gateway that returns an HTML or plain-text error page, made `readValue` throw before the client could fall back, replacing the real error with a raw parse failure. That parse failure (a `JsonReadException`) is now caught and treated the same as a `422` without validation details: a `DoclingServeClientException` carrying the status code and the response body. A failure that is not a `JsonReadException`, such as a broken custom deserializer, still propagates unchanged.
* **Fix: `vlmPipelineModelLocal` and `vlmPipelineModelApi` are now typed as `VlmModelLocal` and `VlmModelApi`** — These two deprecated `ConvertDocumentOptions` properties were declared as `String` since this library's first release, so a caller could never actually set a local or API model through them: Docling Serve expects an object, and a `String` serializes to a JSON string instead. They now use the existing `VlmModelLocal` and `VlmModelApi` types, which were already fully modeled but never wired up. Both types also gain a `temperature` field, mirroring a `docling-jobkit` field they were missing.

### 0.6.6

* **New `DocumentRequest` sealed base class** — `ConvertDocumentRequest`, `BatchConvertDocumentRequest`, and `ChunkDocumentRequest` now extend a common `DocumentRequest` abstract class in the `ai.docling.serve.api.request` package. This enables polymorphism when working with different request types — for example, accepting a `DocumentRequest` and dispatching to the correct endpoint based on the concrete type via pattern matching.
* **New `ProcessedDocumentResponse` sealed base class** — `ConvertDocumentResponse` and `ChunkDocumentResponse` now extend a common `ProcessedDocumentResponse` abstract class in the `ai.docling.serve.api.response` package. This enables polymorphic handling of document processing responses — for example, using `ProcessedDocumentResponse` as a type bound in generic APIs that work with both conversion and chunking results.
* **`toBuilder()` on the `DocumentRequest` base type** — `DocumentRequest` (and the intermediate `ChunkDocumentRequest`) now expose `toBuilder()`, so a request can be cloned and modified through the base type without first pattern-matching on the concrete subtype. This makes it possible to inject a `source` or `target` once — polymorphically — before dispatching, e.g. `request.toBuilder().source(source).build()`.

### 0.6.1

* **New batch conversion support** — Added `convertSourceBatch()` and `convertSourceBatchAsync()` methods to `DoclingServeConvertApi` for the new `/v1/convert/source/batch` endpoint. Submit multiple HTTP or S3 sources for batch processing with optional webhook callbacks for progress notifications. Requires docling-serve v1.22.0+.
* **New `BatchConvertDocumentRequest`** — Request model for batch conversions, supporting `sources` (HTTP or S3), `target` (PresignedUrlTarget or S3Target), conversion `options`, and optional `callbacks` (webhook specifications).
* **New `CallbackSpec`** — Webhook callback specification for receiving progress notifications during batch processing, with `url`, `headers`, and optional `caCert` fields.
* **New `maxNumElements` field on `S3Source`** — Caps the number of S3 objects processed in a single batch, useful when the source bucket contains many objects.
* **New `PresignedUrlTarget` request target** — Request server-managed presigned-URL delivery by setting `target` to `PresignedUrlTarget`. The docling-serve instance uploads each output artifact to its configured object storage and returns time-limited presigned download URLs in the response. Requires docling-serve v1.22.0+.
* **New `PreSignedUrlConvertResponse` response type** — Returned when using `PresignedUrlTarget`. Contains per-document results in a `documents` list, where each `DocumentArtifactItem` carries the conversion status and a list of `ArtifactRef` entries with presigned download URLs for each output format.
* **New supporting types** — `DocumentArtifactItem`, `ArtifactRef`, `ArtifactType`, `ConversionStatus`, `ProfilingItem`, `ProfilingScope`.
* Added `numPartiallySucceeded` field to `PreSignedUrlConvertDocumentResponse` to align with the current OpenAPI spec.
* Upgraded default Testcontainers image from v1.19.0 to v1.24.0.

### 0.5.0

#### Breaking Changes

* **`ConvertDocumentResponse` is now an abstract class** with three concrete implementations:
    * `InBodyConvertDocumentResponse` - Response content embedded directly in the response body
    * `ZipArchiveConvertDocumentResponse` - Response content packaged and returned as a ZIP archive
    * `PreSignedUrlConvertDocumentResponse` - Response content packaged as a ZIP archive and uploaded to an S3 bucket or a pre-signed URL and statistical data is returned.
* A discriminator method `getResponseType()` is provided to determine the response type, returning one of:
    * `ResponseType.IN_BODY`
    * `ResponseType.ZIP_ARCHIVE`
    * `ResponseType.PRE_SIGNED_URL`
* **Response type determination logic:**
    * `InBodyConvertDocumentResponse` (`ResponseType.IN_BODY`) - Returned when:
        * Target is `InBodyTarget` (default) AND only a single source is provided
    * `ZipArchiveConvertDocumentResponse` (`ResponseType.ZIP_ARCHIVE`) - Returned when:
        * Target is `ZipTarget` OR
        * Multiple sources are provided with default or `InBodyTarget`
    * `PreSignedUrlConvertDocumentResponse` (`ResponseType.PRE_SIGNED_URL`) - Returned when:
        * Target is `S3Target` or `PutTarget`
* **Migration guide:** Use `getResponseType()` to determine the concrete type and cast accordingly, or use pattern matching (Java 16+) or instanceof checks to handle different response types.

### 0.4.7

* Support configuring timeouts in `DoclingServeApi.Builder` via `connectTimeout(Duration)` and `requestTimeout(Duration)`.
* Fix incorrect values in `OcrEngine` enum.

### 0.4.4

* Fix: path component in `baseUrl` is now correctly preserved when building API request URIs.

### 0.4.3

* Add S3-based source and target support with enhanced extensibility.
* Introduce API extension point and enhance builder usage.

### 0.4.2

* Migrate from `java.util.logging` to SLF4J for logging.
* Fix custom `Duration` serializers with `ChronoUnit` support.
* Fix JSON property name from `options` to `convert_options` in chunk document requests.

### 0.4.1

* Handle validation errors returned by Docling Serve (i.e. `422` responses).

### 0.4.0

* Implementation of the Docling Serve clear and task APIs in `docling-serve-api` and `docling-serve-client`.
* Adding `pretty-print` configuration option to `DoclingServeClient` to enable pretty printing of JSON requests and responses.
* Adding the ability to specify an api key for the Docling Serve Testcontainer.
* Adding the ability to specify the api key for the Docling Serve requests.
* Adding async conversion support via `convertSourceAsync(ConvertDocumentRequest)` which returns a `CompletableFuture<ConvertDocumentResponse>`. The method handles all polling internally and completes the future when the conversion is done. Configurable via `asyncPollInterval(Duration)` and `asyncTimeout(Duration)` builder methods.
* Adding async chunking support.
* Adding convenience methods for chunking/converting local files.
* Added Javadoc comments for classes in the `ai.docling.serve.api` package.

### 0.3.0

* The classes in the `docling-serve-api` module have been moved from the `ai.docling.api.serve` package to the `ai.docling.serve.api` package.
* The classes in the `docling-serve-client` module have been moved from the `ai.docling.client.serve` package to the `ai.docling.serve.client` package.
* The classes in the `docling-core` module have been moved from the `ai.docling.api.core` package to the `ai.docling.core` package.
* The `DoclingServeApi` provides two new methods: `chunkSourceWithHierarchicalChunker()` for chunking a source document with a hierarchical chunker and `chunkSourceWithHybridChunker()` for chunking a source document with a hybrid chunker. Read more about Docling chunkers in the [Chunking](https://docling-project.github.io/docling/concepts/chunking/) section of the Docling documentation.
* Module info files have been added to all of the modules
