"""Regenerate the Markdown and plain-text export golden files with Python docling-core.

The golden files are pinned to docling-core v2.108.0 (the version recorded in
``docling-core/src/test/resources/export/DOCLING_CORE_VERSION``). To regenerate them,
from the root of this repository:

1. Create a virtual environment and install that exact version::

       python -m venv .venv
       .venv/bin/pip install docling-core==2.108.0

2. Clone docling-core at the same tag, for its test data::

       git clone --branch v2.108.0 --depth 1 https://github.com/docling-project/docling-core.git ../docling-core-py

3. Run this script, which writes into the golden directory of the test resources::

       .venv/bin/python docling-core/src/test/python/generate_golden_files.py \
           ../docling-core-py/tests/data/doc docling-core/src/test/resources/export/golden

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
"""

import json
import re
import sys
from importlib.metadata import version
from pathlib import Path

from docling_core.types.doc import DocItemLabel, DoclingDocument, ImageRef
from docling_core.types.doc.common.reference import MediaRef

SOURCES = {
    "2206.01062": "2206.01062.yaml.dt.json",
    "2408.09869v3_enriched": "2408.09869v3_enriched.json",
    "activities": "activities.json",
    "barchart": "barchart.json",
    "checkboxes": "checkboxes.json",
    "constructed_doc": "constructed_doc.embedded.json.gt",
    "cross_page_lists": "cross_page_lists.json",
    "dummy_doc": "dummy_doc.yaml",
    "inline_and_formatting": "inline_and_formatting.yaml",
    "multi_captions_footnotes": "multi_captions_footnotes.json",
    "polymers": "polymers.json",
    "rich_table": "rich_table.out.yaml",
    "table_footnotes_496": "table_footnotes_496.json",
}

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
    (out_dir / f"{name}.json").write_text(text, encoding="utf-8")
    (out_dir / f"{name}.md").write_text(markdown, encoding="utf-8")
    (out_dir / f"{name}.txt").write_text(plain, encoding="utf-8")


src_dir, out_dir = Path(sys.argv[1]), Path(sys.argv[2])
out_dir.mkdir(parents=True, exist_ok=True)
for name, src in SOURCES.items():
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
(out_dir.parent / "DOCLING_CORE_VERSION").write_text(version("docling-core") + "\n", encoding="utf-8")
