# Welcome to the Docling Java Project!

![Docling Java](docs/src/doc/docs/assets/img/docling-java.png)

This is the repository for Docling Java, a Java API for using [Docling](https://github.com/docling-project).

[![Docs](https://img.shields.io/badge/docs-live-brightgreen)](https://docling-project.github.io/docling-java/)
[![docling-core version](https://img.shields.io/maven-central/v/ai.docling/docling-core?label=docling-core
)](https://docling-project.github.io/docling-java/dev/core)
[![docling-serve-api version](https://img.shields.io/maven-central/v/ai.docling/docling-serve-api?label=docling-serve-api
)](https://docling-project.github.io/docling-java/dev/docling-serve/serve-api/)
[![docling-serve-client version](https://img.shields.io/maven-central/v/ai.docling/docling-serve-client?label=docling-serve-client)](https://docling-project.github.io/docling-java/dev/docling-serve/serve-client/)
[![docling-testcontainers version](https://img.shields.io/maven-central/v/ai.docling/docling-testcontainers?label=docling-testcontainers)](https://docling-project.github.io/docling-java/dev/testcontainers/)
[![License MIT](https://img.shields.io/github/license/docling-project/docling-java)](https://opensource.org/licenses/MIT)
[![codecov](https://codecov.io/gh/docling-project/docling-java/branch/main/graph/badge.svg)](https://codecov.io/gh/docling-project/docling-java)
[![Discord](https://img.shields.io/discord/1399788921306746971?color=6A7EC2&logo=discord&logoColor=ffffff)](https://docling.ai/discord)
[![OpenSSF Best Practices](https://www.bestpractices.dev/projects/11397/badge)](https://www.bestpractices.dev/projects/11397)

[Docling](https://github.com/docling-project) simplifies document processing, parsing diverse formats, including advanced PDF understanding, and providing seamless integrations with the Generative AI ecosystem.

## Features

* 🗂️ Parsing of [multiple document formats][supported_formats] incl. PDF, DOCX, PPTX, XLSX, HTML, WAV, MP3, VTT, images (PNG, TIFF, JPEG, ...), and more
* 📑 Advanced PDF understanding incl. page layout, reading order, table structure, code, formulas, image classification, and more
* 🧬 Unified, expressive [DoclingDocument][docling_document] representation format
* ↪️ Various [export formats][supported_formats] and options, including Markdown, HTML, [DocTags](https://arxiv.org/abs/2503.11576) and lossless JSON
* 🔒 Local execution capabilities for sensitive data and air-gapped environments
* 🤖 Plug-and-play [integrations][integrations] including [LangChain4j](https://docs.langchain4j.dev/)
* 🔍 Extensive OCR support for scanned PDFs and images
* 👓 Support of several Visual Language Models ([GraniteDocling](https://huggingface.co/ibm-granite/granite-docling-258M))
* 🎙️ Audio support with Automatic Speech Recognition (ASR) models

## Documentation

[See the documentation](https://docling-project.github.io/docling-java/) for complete information on the [various artifacts](#artifacts) that are provided by this project.

## Artifacts

This project provides the following artifacts:

- [`docling-core`](docling-core): Java API for working with the data types used by Docling for document representation (see [Docling Core](https://github.com/docling-project/docling-core)).
- [`docling-serve-api`](docling-serve/docling-serve-api): Java API for interacting with a [Docling Serve](https://github.com/docling-project/docling-serve) backend. It's framework‑agnostic.
- [`docling-serve-client`](docling-serve/docling-serve-client): A reference implementation of the [`docling-serve-api`](docling-serve/docling-serve-api) using Java's [`HttpClient`](https://openjdk.org/groups/net/httpclient/intro.html) and [Jackson](https://github.com/FasterXML/jackson) to connect to a [Docling Serve](https://github.com/docling-project/docling-serve) endpoint.
- [`docling-testcontainers`](docling-testcontainers): A [Testcontainers module](https://testcontainers.com/) for running Docling in a Docker container.
- [`docling-bom`](docling-bom): A Maven BOM (`ai.docling:docling-bom`) that aligns the versions of all the artifacts above.

The [`docling-testing`](docling-testing) directory holds internal, unpublished test tooling: GraalVM Native Image smoke tests and a Docling Serve version-compatibility tester.

## Getting started

Use `DoclingServeApi.convertSource()` to convert individual documents (make sure both `docling-serve-api` and `docling-serve-client` are on your classpath).

For example:

```java
import ai.docling.serve.api.DoclingServeApi;
import ai.docling.serve.api.convert.request.ConvertDocumentRequest;
import ai.docling.serve.api.convert.request.source.HttpSource;
import ai.docling.serve.api.convert.response.InBodyConvertDocumentResponse;

DoclingServeApi doclingServeApi = DoclingServeApi.builder()
    .baseUrl("<location of docling serve instance>")
    .build();

ConvertDocumentRequest request = ConvertDocumentRequest.builder()
    .source(
        HttpSource.builder()
            .url(URI.create("https://arxiv.org/pdf/2408.09869"))
            .build()
    )
    .build();

InBodyConvertDocumentResponse response = (InBodyConvertDocumentResponse) doclingServeApi.convertSource(request);
System.out.println(response.getDocument().getMarkdownContent());
```

If you're unsure of the concrete type returned by the convert API, you can handle it dynamically using the `getResponseType()` method:

```java
import ai.docling.serve.api.convert.response.ResponseType;

// ... your code to create and configure the request ...

var result = doclingServeApi.convertSource(request);

switch(result.getResponseType()) {
    case ResponseType.IN_BODY -> // Response is InBodyConvertDocumentResponse
    case ResponseType.ZIP_ARCHIVE -> // Response is ZipArchiveConvertDocumentResponse
    case ResponseType.PRE_SIGNED_URL -> // Response is PreSignedUrlConvertDocumentResponse
    case ResponseType.PRE_SIGNED_URL_RESPONSE -> // Response is PreSignedUrlConvertResponse (with per-document artifact download URLs)
}
```
More [usage information](https://docling-project.github.io/docling-java) is available in the docs.

## Get help and support

Please feel free to connect with us using the [discussion section](https://github.com/docling-project/docling-java/discussions).

## Contributing

Please read [Contributing to Docling Java](CONTRIBUTING.md) for details.

## License

The Docling codebase is under MIT license.
For individual model usage, please refer to the model licenses found in the original packages.

### IBM ❤️ Open Source AI

The project was started by the AI for knowledge team at IBM Research Zurich.

[supported_formats]: https://docling-project.github.io/docling/usage/supported_formats/
[docling_document]: https://docling-project.github.io/docling/concepts/docling_document/
[integrations]: https://docling-project.github.io/docling/integrations/

## Contributors ✨

Thanks goes to these wonderful people ([emoji key](https://allcontributors.org/docs/en/emoji-key)):

<!-- ALL-CONTRIBUTORS-LIST:START - Do not remove or modify this section -->
<!-- prettier-ignore-start -->
<!-- markdownlint-disable -->
<table>
  <tbody>
    <tr>
      <td align="center" valign="top" width="14.28%"><a href="https://developers.redhat.com/author/eric-deandrea"><img src="https://avatars.githubusercontent.com/u/363447?v=4&size=100" width="100px" height="100px" alt="Eric Deandrea"/><br /><sub><b>Eric Deandrea</b></sub></a><br /><a href="#code-edeandrea" title="Code">💻</a> <a href="#content-edeandrea" title="Content">🖋</a> <a href="#doc-edeandrea" title="Documentation">📖</a> <a href="#ideas-edeandrea" title="Ideas, Planning, & Feedback">🤔</a> <a href="#infra-edeandrea" title="Infrastructure (Hosting, Build-Tools, etc)">🚇</a> <a href="#maintenance-edeandrea" title="Maintenance">🚧</a> <a href="#projectManagement-edeandrea" title="Project Management">📆</a> <a href="#test-edeandrea" title="Tests">⚠️</a> <a href="#review-edeandrea" title="Reviewed Pull Requests">👀</a></td>
      <td align="center" valign="top" width="14.28%"><a href="http://thomasvitale.com"><img src="https://avatars.githubusercontent.com/u/8523418?v=4&size=100" width="100px" height="100px" alt="Thomas Vitale"/><br /><sub><b>Thomas Vitale</b></sub></a><br /><a href="#code-ThomasVitale" title="Code">💻</a> <a href="#content-ThomasVitale" title="Content">🖋</a> <a href="#doc-ThomasVitale" title="Documentation">📖</a> <a href="#ideas-ThomasVitale" title="Ideas, Planning, & Feedback">🤔</a> <a href="#infra-ThomasVitale" title="Infrastructure (Hosting, Build-Tools, etc)">🚇</a> <a href="#maintenance-ThomasVitale" title="Maintenance">🚧</a> <a href="#projectManagement-ThomasVitale" title="Project Management">📆</a> <a href="#test-ThomasVitale" title="Tests">⚠️</a> <a href="#review-ThomasVitale" title="Reviewed Pull Requests">👀</a></td>
      <td align="center" valign="top" width="14.28%"><a href="http://www.lordofthejars.com"><img src="https://avatars.githubusercontent.com/u/1517153?v=4&size=100" width="100px" height="100px" alt="Alex Soto"/><br /><sub><b>Alex Soto</b></sub></a><br /><a href="#ideas-lordofthejars" title="Ideas, Planning, & Feedback">🤔</a> <a href="#projectManagement-lordofthejars" title="Project Management">📆</a></td>
      <td align="center" valign="top" width="14.28%"><a href="http://ibm.biz/cesar-berrospi"><img src="https://avatars.githubusercontent.com/u/75900930?v=4&size=100" width="100px" height="100px" alt="Cesar Berrospi Ramis"/><br /><sub><b>Cesar Berrospi Ramis</b></sub></a><br /><a href="#ideas-ceberam" title="Ideas, Planning, & Feedback">🤔</a></td>
      <td align="center" valign="top" width="14.28%"><a href="http://ibm.biz/michele-dolfi"><img src="https://avatars.githubusercontent.com/u/97102151?v=4&size=100" width="100px" height="100px" alt="Michele Dolfi"/><br /><sub><b>Michele Dolfi</b></sub></a><br /><a href="#design-dolfim-ibm" title="Design">🎨</a> <a href="#ideas-dolfim-ibm" title="Ideas, Planning, & Feedback">🤔</a> <a href="#infra-dolfim-ibm" title="Infrastructure (Hosting, Build-Tools, etc)">🚇</a> <a href="#question-dolfim-ibm" title="Answering Questions">💬</a></td>
      <td align="center" valign="top" width="14.28%"><a href="http://oscerd.github.io"><img src="https://avatars.githubusercontent.com/u/5106647?v=4&size=100" width="100px" height="100px" alt="Andrea Cosentino"/><br /><sub><b>Andrea Cosentino</b></sub></a><br /><a href="#design-oscerd" title="Design">🎨</a> <a href="#promotion-oscerd" title="Promotion">📣</a> <a href="#ideas-oscerd" title="Ideas, Planning, & Feedback">🤔</a> <a href="#code-oscerd" title="Code">💻</a> <a href="#doc-oscerd" title="Documentation">📖</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/jmb-streamsets"><img src="https://avatars.githubusercontent.com/u/91207515?v=4&size=100" width="100px" height="100px" alt="jmb-streamsets"/><br /><sub><b>jmb-streamsets</b></sub></a><br /><a href="#ideas-jmb-streamsets" title="Ideas, Planning, & Feedback">🤔</a> <a href="#design-jmb-streamsets" title="Design">🎨</a></td>
    </tr>
    <tr>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/insectengine"><img src="https://avatars.githubusercontent.com/u/928656?v=4&size=100" width="100px" height="100px" alt="insectengine"/><br /><sub><b>insectengine</b></sub></a><br /><a href="#content-insectengine" title="Content">🖋</a> <a href="#design-insectengine" title="Design">🎨</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/maxmnemonic"><img src="https://avatars.githubusercontent.com/u/101627549?v=4&size=100" width="100px" height="100px" alt="Maxim Lysak"/><br /><sub><b>Maxim Lysak</b></sub></a><br /><a href="#content-maxmnemonic" title="Content">🖋</a> <a href="#design-maxmnemonic" title="Design">🎨</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/warnulf"><img src="https://avatars.githubusercontent.com/u/4599260?v=4&size=100" width="100px" height="100px" alt="warnulf"/><br /><sub><b>warnulf</b></sub></a><br /><a href="#bug-warnulf" title="Bug reports">🐛</a></td>
      <td align="center" valign="top" width="14.28%"><a href="http://pipestream.ai"><img src="https://avatars.githubusercontent.com/u/313612?v=4&size=100" width="100px" height="100px" alt="Kristian Rickert"/><br /><sub><b>Kristian Rickert</b></sub></a><br /><a href="#code-krickert" title="Code">💻</a> <a href="#ideas-krickert" title="Ideas, Planning, & Feedback">🤔</a> <a href="#doc-krickert" title="Documentation">📖</a> <a href="#test-krickert" title="Tests">⚠️</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/KaleabArgaw"><img src="https://avatars.githubusercontent.com/u/49553213?v=4&size=100" width="100px" height="100px" alt="Kaleab A."/><br /><sub><b>Kaleab A.</b></sub></a><br /><a href="#code-KaleabArgaw" title="Code">💻</a> <a href="#doc-KaleabArgaw" title="Documentation">📖</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/mohammedfaisal"><img src="https://avatars.githubusercontent.com/u/3139595?v=4&size=100" width="100px" height="100px" alt="Mohammed Faisal"/><br /><sub><b>Mohammed Faisal</b></sub></a><br /><a href="#code-mohammedfaisal" title="Code">💻</a> <a href="#test-mohammedfaisal" title="Tests">⚠️</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/ArpanKrChakraborty"><img src="https://avatars.githubusercontent.com/u/60729468?v=4&size=100" width="100px" height="100px" alt="Arpan Chakraborty"/><br /><sub><b>Arpan Chakraborty</b></sub></a><br /><a href="#code-ArpanKrChakraborty" title="Code">💻</a> <a href="#test-ArpanKrChakraborty" title="Tests">⚠️</a> <a href="#content-ArpanKrChakraborty" title="Content">🖋</a> <a href="#doc-ArpanKrChakraborty" title="Documentation">📖</a></td>
    </tr>
    <tr>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/rkmangal23"><img src="https://avatars.githubusercontent.com/u/124988810?v=4&size=100" width="100px" height="100px" alt="Rohan Kurian"/><br /><sub><b>Rohan Kurian</b></sub></a><br /><a href="#code-rkmangal23" title="Code">💻</a> <a href="#doc-rkmangal23" title="Documentation">📖</a> <a href="#ideas-rkmangal23" title="Ideas, Planning, & Feedback">🤔</a> <a href="#tool-rkmangal23" title="Tools">🔧</a> <a href="#test-rkmangal23" title="Tests">⚠️</a> <a href="#infra-rkmangal23" title="Infrastructure (Hosting, Build-Tools, etc)">🚇</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/NelsonMeleth"><img src="https://avatars.githubusercontent.com/u/21080704?v=4&size=100" width="100px" height="100px" alt="Nelson Baby"/><br /><sub><b>Nelson Baby</b></sub></a><br /><a href="#code-NelsonMeleth" title="Code">💻</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/dan-m62"><img src="https://avatars.githubusercontent.com/u/267069390?v=4&size=100" width="100px" height="100px" alt="dan-m62"/><br /><sub><b>dan-m62</b></sub></a><br /><a href="#code-dan-m62" title="Code">💻</a> <a href="#ideas-dan-m62" title="Ideas, Planning, & Feedback">🤔</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://romankudryashov.com"><img src="https://avatars.githubusercontent.com/u/37952224?v=4&size=100" width="100px" height="100px" alt="Roman Kudryashov"/><br /><sub><b>Roman Kudryashov</b></sub></a><br /><a href="#bug-rkudryashov" title="Bug reports">🐛</a></td>
      <td align="center" valign="top" width="14.28%"><a href="http://linkedin.com/in/margi212"><img src="https://avatars.githubusercontent.com/u/39212098?v=4&size=100" width="100px" height="100px" alt="Margi"/><br /><sub><b>Margi</b></sub></a><br /><a href="#test-margi212" title="Tests">⚠️</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/seanJosephFitzpatrick"><img src="https://avatars.githubusercontent.com/u/9217947?v=4&size=100" width="100px" height="100px" alt="Sean Fitzpatrick"/><br /><sub><b>Sean Fitzpatrick</b></sub></a><br /><a href="#test-seanJosephFitzpatrick" title="Tests">⚠️</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/swetasamasti2310"><img src="https://avatars.githubusercontent.com/u/30685943?v=4&size=100" width="100px" height="100px" alt="Sweta Kumari"/><br /><sub><b>Sweta Kumari</b></sub></a><br /><a href="#maintenance-swetasamasti2310" title="Maintenance">🚧</a></td>
    </tr>
    <tr>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/Ashfaqbs"><img src="https://avatars.githubusercontent.com/u/105435085?v=4&size=100" width="100px" height="100px" alt="Ashfaq"/><br /><sub><b>Ashfaq</b></sub></a><br /><a href="#code-Ashfaqbs" title="Code">💻</a> <a href="#bug-Ashfaqbs" title="Bug reports">🐛</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/Naman-Gururani"><img src="https://avatars.githubusercontent.com/u/91726734?v=4&size=100" width="100px" height="100px" alt="Naman-Gururani"/><br /><sub><b>Naman-Gururani</b></sub></a><br /><a href="#code-Naman-Gururani" title="Code">💻</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/Krambamboli"><img src="https://avatars.githubusercontent.com/u/43171471?v=4&size=100" width="100px" height="100px" alt="Olischn"/><br /><sub><b>Olischn</b></sub></a><br /><a href="#ideas-Krambamboli" title="Ideas, Planning, & Feedback">🤔</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/WMK666666"><img src="https://avatars.githubusercontent.com/u/315818601?v=4&size=100" width="100px" height="100px" alt="WMK666666"/><br /><sub><b>WMK666666</b></sub></a><br /><a href="#code-WMK666666" title="Code">💻</a> <a href="#test-WMK666666" title="Tests">⚠️</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/Ashfaqbs"><img src="https://avatars.githubusercontent.com/u/105435085?v=4?s=100" width="100px;" alt="Ashfaq"/><br /><sub><b>Ashfaq</b></sub></a><br /><a href="#code-Ashfaqbs" title="Code">💻</a> <a href="#bug-Ashfaqbs" title="Bug reports">🐛</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/Naman-Gururani"><img src="https://avatars.githubusercontent.com/u/91726734?v=4?s=100" width="100px;" alt="Naman-Gururani"/><br /><sub><b>Naman-Gururani</b></sub></a><br /><a href="#code-Naman-Gururani" title="Code">💻</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/Krambamboli"><img src="https://avatars.githubusercontent.com/u/43171471?v=4?s=100" width="100px;" alt="Olischn"/><br /><sub><b>Olischn</b></sub></a><br /><a href="#ideas-Krambamboli" title="Ideas, Planning, & Feedback">🤔</a></td>
    </tr>
    <tr>
        <td align="center" valign="top" width="14.28%"><a href="https://raphaelfakhri.com"><img src="https://avatars.githubusercontent.com/u/153192858?v=4?s=100" width="100px;" alt="Raphael Fakhri"/><br /><sub><b>Raphael Fakhri</b></sub></a><br /><a href="#bug-RaphaelFakhri" title="Bug reports">🐛</a> <a href="#code-RaphaelFakhri" title="Code">💻</a></td>
    </tr>
  </tbody>
</table>

<!-- markdownlint-restore -->
<!-- prettier-ignore-end -->

<!-- ALL-CONTRIBUTORS-LIST:END -->

This project follows the [all-contributors](https://github.com/all-contributors/all-contributors) specification. Contributions of any kind are welcome!
