"""Write the JSON Schema of docling-core's DoclingDocument for the Java model parity check.

The schema is the one pydantic generates with DoclingDocument.model_json_schema(), the same
call docling-core uses for its published docs/DoclingDocument.json. It is the validation
schema: DoclingDocument has a custom serializer, so its serialization schema is only a free
form object and can't be compared with anything.

The validation schema leaves out computed fields (such as TableData.grid), which docling-core
writes but never reads. This script adds each one to the properties of its model, as pydantic
writes it in that model's serialization schema: marked "readOnly": true and not required.

Gradle runs this script at build time, pinned to doclingCoreVersion, and the model-parity
command compares the Java model with its output.

Usage (Gradle runs this, with the pinned docling-core installed):

    generate_docling_document_schema.py --output <file.json>
"""
import argparse
import json

from pydantic import BaseModel

from docling_core.types.doc import DoclingDocument


def docling_models():
    """Map each class name to the docling-core pydantic models with that name."""
    models = {}
    pending = [BaseModel]

    while pending:
        for subclass in pending.pop().__subclasses__():
            pending.append(subclass)

            if subclass.__module__.startswith("docling_core."):
                models.setdefault(subclass.__name__, set()).add(subclass)

    return models


def add_computed_fields(schema, definition, model):
    if not model.model_computed_fields:
        return

    serialization = model.model_json_schema(mode="serialization")

    for name, field in sorted(model.model_computed_fields.items()):
        key = field.alias or name
        definition.setdefault("properties", {})[key] = serialization["properties"][key]

    for name, nested in serialization.get("$defs", {}).items():
        schema.setdefault("$defs", {}).setdefault(name, nested)


def check_computed_grid(schema, models):
    """Check grid generation only while TableData declares a computed grid."""
    candidates = models.get("TableData", ())
    if not any("grid" in model.model_computed_fields for model in candidates):
        return

    grid = schema.get("$defs", {}).get("TableData", {}).get("properties", {}).get("grid")

    if not grid or grid.get("readOnly") is not True:
        raise SystemExit("TableData.grid is missing from the generated schema or is not marked readOnly")


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--output", required=True, help="The JSON file to write.")
    args = parser.parse_args()

    schema = DoclingDocument.model_json_schema()
    models = docling_models()

    add_computed_fields(schema, schema, DoclingDocument)

    # Enums aren't pydantic models and have no computed fields; a name shared by several models is skipped, as the schema can't tell them apart.
    for name, definition in sorted(schema.get("$defs", {}).items()):
        candidates = models.get(name, set())

        if len(candidates) == 1:
            add_computed_fields(schema, definition, next(iter(candidates)))

    check_computed_grid(schema, models)

    with open(args.output, "w", encoding="utf-8", newline="\n") as out:
        json.dump(schema, out, ensure_ascii=False, indent=2, sort_keys=True)
        out.write("\n")


if __name__ == "__main__":
    main()
