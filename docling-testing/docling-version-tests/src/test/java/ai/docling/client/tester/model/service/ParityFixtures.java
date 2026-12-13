package ai.docling.client.tester.model.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Small Java models for {@link ModelParityCheckerTests}: {@link InSync} matches {@link #SCHEMA}, {@link Drifted} differs from it in every way the
 * checker reports, and {@link Merged} folds a subtype into its base the way the Java {@code TableCell} holds {@code RichTableCell}.
 */
final class ParityFixtures {
  static final String SCHEMA = """
      {
        "title": "Doc",
        "type": "object",
        "required": ["name"],
        "properties": {
          "version": {"default": "1.2.0", "type": "string"},
          "name": {"type": "string"},
          "origin": {"anyOf": [{"$ref": "#/$defs/Origin"}, {"type": "null"}], "default": null},
          "layer": {"$ref": "#/$defs/Layer", "default": "body"},
          "items": {
            "type": "array",
            "default": [],
            "items": {
              "discriminator": {"propertyName": "kind", "mapping": {"picture": "#/$defs/PictureItem", "text": "#/$defs/TextItem"}},
              "oneOf": [{"$ref": "#/$defs/TextItem"}, {"$ref": "#/$defs/PictureItem"}]
            }
          }
        },
        "$defs": {
          "Origin": {
            "type": "object",
            "required": ["uri"],
            "properties": {
              "uri": {"anyOf": [{"format": "uri", "type": "string"}, {"format": "path", "type": "string"}]},
              "size": {"type": "integer"}
            }
          },
          "Layer": {"enum": ["body", "furniture"], "type": "string"},
          "Script": {"enum": ["baseline", "sub", "super"], "type": "string"},
          "Meta": {
            "type": "object",
            "additionalProperties": true,
            "properties": {"summary": {"anyOf": [{"type": "string"}, {"type": "null"}], "default": null}}
          },
          "TextItem": {
            "type": "object",
            "additionalProperties": false,
            "required": ["kind", "text"],
            "properties": {
              "kind": {"const": "text", "type": "string"},
              "text": {"type": "string"},
              "label": {"enum": ["text", "title"], "type": "string"},
              "script": {"$ref": "#/$defs/Script", "default": "baseline"},
              "meta": {"anyOf": [{"$ref": "#/$defs/Meta"}, {"type": "null"}], "default": null}
            }
          },
          "PictureItem": {
            "type": "object",
            "properties": {
              "kind": {"const": "picture", "type": "string"},
              "scale": {"type": "number"}
            }
          }
        }
      }
      """;

  static final String MERGED_SCHEMA = """
      {
        "title": "Table",
        "type": "object",
        "properties": {
          "cells": {"type": "array", "items": {"anyOf": [{"$ref": "#/$defs/RichCell"}, {"$ref": "#/$defs/Cell"}]}},
          "grid": {"type": "array", "readOnly": true, "items": {"type": "array", "items": {"$ref": "#/$defs/Cell"}}}
        },
        "$defs": {
          "Cell": {"type": "object", "properties": {"text": {"type": "string"}}},
          "RichCell": {"type": "object", "properties": {"text": {"type": "string"}, "ref": {"type": "string"}}}
        }
      }
      """;

  private ParityFixtures() {
  }

  static final class InSync {
    static final class Doc {
      @JsonProperty("version")
      @Nullable
      String version;

      @JsonProperty("name")
      String name;

      @JsonProperty("origin")
      @Nullable
      Origin origin;

      @JsonProperty("layer")
      @Nullable
      Layer layer;

      @JsonProperty("items")
      List<Item> items;
    }

    static final class Origin {
      @JsonProperty("uri")
      String uri;

      @JsonProperty("size")
      @Nullable
      Long size;
    }

    enum Layer {
      @JsonProperty("body")
      BODY,
      @JsonProperty("furniture")
      FURNITURE
    }

    enum Script {
      @JsonProperty("baseline")
      BASELINE,
      @JsonProperty("sub")
      SUB,
      @JsonProperty("super")
      SUPER
    }

    enum Label {
      @JsonProperty("text")
      TEXT,
      @JsonProperty("title")
      TITLE,
      @JsonProperty("caption")
      CAPTION
    }

    static final class Meta {
      @JsonProperty("summary")
      @Nullable
      String summary;

      private final Map<String, Object> extra = new HashMap<>();

      @JsonAnySetter
      void set(String key, Object value) {
        this.extra.put(key, value);
      }
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "kind", visible = true)
    @JsonSubTypes({
        @JsonSubTypes.Type(value = TextItem.class, name = "text"),
        @JsonSubTypes.Type(value = PictureItem.class, name = "picture")
    })
    sealed interface Item permits TextItem, PictureItem {
    }

    static final class TextItem implements Item {
      @JsonProperty("kind")
      String kind;

      @JsonProperty("text")
      String text;

      @JsonProperty("label")
      @Nullable
      Label label;

      @JsonProperty("script")
      @Nullable
      Script script;

      @JsonProperty("meta")
      @Nullable
      Meta meta;
    }

    static final class PictureItem implements Item {
      @JsonProperty("kind")
      String kind;

      @JsonProperty("scale")
      @Nullable
      Double scale;
    }
  }

  static final class Drifted {
    static final class Doc {
      // Missing: version (a property) and origin, so that Origin has no Java class.
      @JsonProperty("name")
      @Nullable
      String name;

      @JsonProperty("layer")
      @Nullable
      String layer;

      @JsonProperty("items")
      List<Item> items;
    }

    enum Script {
      @JsonProperty("baseline")
      BASELINE,
      @JsonProperty("sub")
      SUB,
      @JsonProperty("extra")
      EXTRA
    }

    enum Label {
      @JsonProperty("text")
      TEXT
    }

    static final class Meta {
      @JsonProperty("summary")
      String summary;
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type", visible = true)
    @JsonSubTypes({
        @JsonSubTypes.Type(value = TextItem.class, name = "text"),
        @JsonSubTypes.Type(value = TextItem.class, name = "note")
    })
    sealed interface Item permits TextItem {
    }

    static final class TextItem implements Item {
      @JsonProperty("kind")
      String kind;

      @JsonProperty("text")
      Integer text;

      @JsonProperty("label")
      @Nullable
      Label label;

      @JsonProperty("script")
      @Nullable
      Script script;

      @JsonProperty("meta")
      @Nullable
      Meta meta;

      @JsonProperty("legacy")
      @Nullable
      String legacy;
    }
  }

  static final class Merged {
    static final class Table {
      @JsonProperty("cells")
      List<Cell> cells;
    }

    static final class Cell {
      @JsonProperty("text")
      String text;

      @JsonProperty("ref")
      @Nullable
      String ref;
    }
  }
}
