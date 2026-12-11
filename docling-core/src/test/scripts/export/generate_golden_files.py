"""Write the Markdown and plain-text export golden files with Python docling-core.

Gradle runs this at build time (the ``generateGoldenFiles`` task of ``docling-core``),
with docling-core, tabulate and wcwidth pinned to the versions that the pinned Docling
Serve image locks. The source documents are the ones listed in ``golden_sources.tsv``
(golden name and file name) from docling-core's ``tests/data/doc`` at the tag of that
docling-core version; Gradle downloads that source archive, extracts only the listed
documents and passes the directory as ``--sources`` and the list as ``--manifest``.
Nothing generated is checked in: the golden files are test resources under
``export/golden``, so a Docling Serve bump that changes docling-core, tabulate or wcwidth
regenerates them and reruns the export tests.

For each source document this writes <name>.json (pretty-printed with indent=1),
<name>.md (export_to_markdown()) and <name>.txt (export_to_text()). The JSON is
trimmed to what the default exports read, and the exports are taken from the
trimmed document after it is reloaded:

- page images, provenance, pages and table grids are dropped (the grid is rebuilt
  from the table cells), as the default exports do not use them;
- custom meta fields (``namespace__name``, such as the ``docling_legacy__misc``
  fields Python creates for unknown legacy annotations) and legacy annotations of
  other kinds than classification, description, molecule_data and
  tabular_chart_data are dropped, since the Java export does not render them.

Usage (Gradle runs this, with the pinned packages installed):

    generate_golden_files.py --sources <dir> --manifest <golden_sources.tsv> --output <dir>
"""

import argparse
import json
import os
import re
from pathlib import Path

from docling_core.types.doc import DocItemLabel, DoclingDocument, ImageRef
from docling_core.types.doc.common.reference import MediaRef


def read_manifest(path: Path) -> dict:
    """Map each golden name to its file name in tests/data/doc (blank lines and # comments are skipped)."""
    entries = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.strip() and not line.startswith("#"):
            name, source = line.split("\t")
            entries[name] = source
    return entries


KNOWN_ANNOTATION_KINDS = {"classification", "description", "molecule_data", "tabular_chart_data"}
CUSTOM_FIELD = re.compile(r"^[A-Za-z0-9_]+?__[A-Za-z0-9_]+$")
ITEM_LISTS = ("groups", "texts", "pictures", "tracks", "tables", "key_value_items", "form_items", "field_regions", "field_items")


def strip_custom_fields(meta):
    if isinstance(meta, dict):
        for key in [k for k in meta if CUSTOM_FIELD.match(k)]:
            del meta[key]
        for value in meta.values():
            strip_custom_fields(value)
    elif isinstance(meta, list):
        for value in meta:
            strip_custom_fields(value)


def trim(data: dict) -> dict:
    data["pages"] = {}
    for key in ("body", "furniture"):
        if isinstance(data.get(key), dict):
            strip_custom_fields(data[key].get("meta"))
    for key in ITEM_LISTS:
        for item in data.get(key, []):
            item.pop("prov", None)
            if key != "tracks":
                item.pop("image", None)
            strip_custom_fields(item.get("meta"))
            if "annotations" in item:
                item["annotations"] = [a for a in item["annotations"] if a.get("kind") in KNOWN_ANNOTATION_KINDS]
            if "data" in item:
                item["data"].pop("grid", None)
                for cell in item["data"].get("table_cells", []):
                    cell.pop("bbox", None)
    return data


def has_custom_fields(value) -> bool:
    if isinstance(value, dict):
        return any(CUSTOM_FIELD.match(k) or has_custom_fields(v) for k, v in value.items())
    if isinstance(value, list):
        return any(has_custom_fields(v) for v in value)
    return False


def write_golden(name, doc, out_dir):
    data = trim(doc.export_to_dict())
    trimmed = trim(DoclingDocument.model_validate(data).export_to_dict())
    text = json.dumps(trimmed, ensure_ascii=False, indent=1) + "\n"
    reloaded = DoclingDocument.model_validate_json(text)
    markdown, plain = reloaded.export_to_markdown(), reloaded.export_to_text()
    # the written JSON must reproduce the exports by itself, and carry no custom meta fields
    again = DoclingDocument.model_validate(json.loads(text))
    assert again.export_to_markdown() == markdown and again.export_to_text() == plain, name
    assert not any(has_custom_fields(item.get("meta")) for key in ITEM_LISTS for item in trimmed.get(key, [])), name
    write(out_dir / f"{name}.json", text)
    write(out_dir / f"{name}.md", markdown)
    write(out_dir / f"{name}.txt", plain)


def write(path, content):
    # newline="\n" keeps LF on Windows too; the export tests compare the files byte for byte
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(content)


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--sources", required=True, help="directory with the documents of the manifest, extracted from docling-core's tests/data/doc at the pinned tag")
    parser.add_argument("--manifest", required=True, help="tab-separated golden name and file name of each source document")
    parser.add_argument("--output", required=True, help="directory to create and write the golden files into")
    args = parser.parse_args()

    src_dir, out_dir = Path(args.sources), Path(args.output)
    os.makedirs(out_dir)
    for name, src in read_manifest(Path(args.manifest)).items():
        path = src_dir / src
        doc = DoclingDocument.load_from_yaml(path) if src.endswith(".yaml") else DoclingDocument.load_from_json(path)
        write_golden(name, doc, out_dir)

    doc = DoclingDocument(name="tracks")
    caption = doc.add_text(label=DocItemLabel.CAPTION, text="Interview")
    track = doc.add_track(
        caption=caption,
        image=ImageRef(mimetype="image/png", dpi=72, size={"width": 1, "height": 1}, uri="cover.png"),
        video=MediaRef(mimetype="video/mp4", uri="interview.mp4"),
    )
    doc.add_text(label=DocItemLabel.TEXT, text="Opening remarks", parent=track)
    track = doc.add_track(audio=MediaRef(mimetype="audio/mpeg", uri="closing.mp3"))
    doc.add_text(label=DocItemLabel.TEXT, text="Closing remarks", parent=track)
    write_golden("tracks", doc, out_dir)


if __name__ == "__main__":
    main()
