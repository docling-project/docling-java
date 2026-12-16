# Docling Core

[![docling-core version](https://img.shields.io/badge/docling--core_v{{ gradle.project_version }}-orange)](https://docling-project.github.io/docling-java/{{ gradle.project_version }}/core)

The `docling-core` module provides the core data types used by Docling for document representation. It defines the `DoclingDocument` model, which captures the structure and content of documents across various formats, along with utilities for working with these types.

The base Java version is 17. This module has no external dependencies, making it lightweight and easy to integrate into your projects. It represents the foundational building block for the other Docling Java modules.

## When to use this module

You typically won't need to use this module directly, as it is consumed by higher-level modules like [`docling-serve-api`](docling-serve/serve-api.md) and [`docling-serve-client`](docling-serve/serve-client.md).

## Installation

Add the dependency to your project.

=== "Gradle"

    ``` kotlin
    dependencies {
      implementation("{{ gradle.project_groupId }}:{{ gradle.core_artifactId }}:{{ gradle.project_version }}")
    }
    ```

=== "Maven"

    ``` xml
    <dependency>
      <groupId>{{ gradle.project_groupId }}</groupId>
      <artifactId>{{ gradle.core_artifactId }}</artifactId>
      <version>{{ gradle.project_version }}</version>
    </dependency>
    ```

## GraalVM Native Image

The JAR includes reflection metadata at
`META-INF/native-image/ai.docling/docling-core/reflect-config.json` for Jackson 2
and Jackson 3 serialization and deserialization. It covers `DoclingDocument`, its
nested types, enums, and Lombok builders. GraalVM discovers this metadata
automatically, including in Spring Boot native applications, so application-level
reflection hints for these models are unnecessary.

## Core concepts

The `DoclingDocument` class is the primary representation of a document in Docling. It can be retrieved as the result of a document conversion process against a Docling Serve backend via the [`docling-serve-api`](docling-serve/serve-api.md) or [`docling-serve-client`](docling-serve/serve-client.md) modules.

To learn more about the `DoclingDocument` model and related types, refer to the Docling documentation: [Docling Document](https://docling-project.github.io/docling/concepts/docling_document/).

## Walking a document

The nodes of a `DoclingDocument` share the interfaces `NodeItem`, `DocItem` and `FloatingItem`, which mirror the classes of the same names in Python docling-core. `NodeItem` gives access to `getSelfRef()`, `getParent()`, `getChildren()`, `getContentLayer()` and `getMeta()` for groups and all items, so you can walk the tree without checking the concrete type:

```java
void describe(DoclingDocument.NodeItem node) {
  System.out.println(node.getSelfRef() + " has " + node.getChildren().size() + " children");
  if (node instanceof DoclingDocument.FloatingItem floating) {
    System.out.println("  and " + floating.getCaptions().size() + " captions");
  }
}
```

`DocItem` adds `getProv()`, `getSource()`, `getComments()` and `getLabel()`, and `FloatingItem` adds `getCaptions()`, `getReferences()`, `getFootnotes()` and `getImage()`. Media transcripts are available through `getTracks()`. Each `TrackItem` holds its cue references as children and can include captions, a cover image, and audio or video references. The interfaces are sealed, so the set of node types is known.

## Exporting to Markdown and plain text

`DoclingDocument` can export itself to Markdown and to plain text, like the `export_to_markdown()` and `export_to_text()` methods of Python docling-core:

```java
DoclingDocument doc = ...; // for example, the result of a conversion with Docling Serve

String markdown = doc.toMarkdown();
String text = doc.toText();
```

The output matches `export_to_markdown()` and `export_to_text()` of Python docling-core {{ gradle.docling_core_version }} with their default options: all body content, picture placeholders (`<!-- image -->`), no page breaks and no text wrapping. `toText()` is the Markdown export without Markdown syntax. Both results are computed on the first call and cached; the document is treated as Docling's immutable result.

For fenced code blocks, `toMarkdown()` writes the language from `CodeItem.getCodeLanguage()` in lowercase after the opening backticks. For example, `Python` becomes `python`. A missing or `unknown` language leaves the fence unlabeled. Inline code and plain text omit the language.

Python docling-core versions before 2.109.0 omitted the language from Markdown even when the JSON contained it. If you request both formats from Docling Serve, `getMarkdownContent()` preserves the server's Markdown, while `getJsonContent().toMarkdown()` uses the language in the JSON.

Not covered:

- Non-default export options (page breaks, page/label/range filters, embedded or referenced images, text wrapping, compact tables, layout caption placement)
- Custom meta fields (e.g. `docling_legacy__misc`) and the language, entities and code meta fields, which Python prints as raw object text such as `{'foo': 'bar'}`
- tabulate's multi-line mode, which a cell containing `\r` switches on
- Python's load-time repairs: inline-group spacing for documents older than schema 1.11.0, misplaced list items, table children from rich cells (documents exported by docling-core/docling-serve already include these)
- Complex emoji sequences may not be measured exactly like wcwidth

The display-width tables behind the Markdown table layout are not hand-written. The build generates them, and the differential test corpus, from the `wcwidth` version that Docling Serve locks (`wcwidthVersion` in `gradle.properties`), so they follow Docling Serve automatically. Building `docling-core` needs network access on the first build, to download `uv` and a Python, but no installed Python.
