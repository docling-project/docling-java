package ai.docling.client.tester.parity.service;

import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonPOJOBuilder;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.Nulls;

/**
 * Small Java models for {@link ModelParityCheckerTests}: {@link InSync} matches {@link #SCHEMA}, {@link Drifted} differs from it in every way the
 * checker reports, and {@link Merged} folds a subtype into its base the way the Java {@code TableCell} holds {@code RichTableCell}. The other schemas and
 * models each cover one case that the checker once missed although Jackson rejected the JSON.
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

  // Only the type of RichCell.ref changes, so the property names still match but Cell can't hold a RichCell.
  static final String MERGED_SCHEMA_WITH_MISMATCHED_REF = MERGED_SCHEMA.replace("\"ref\": {\"type\": \"string\"}", "\"ref\": {\"type\": \"integer\"}");

  static final String RECURSIVE_MERGED_SCHEMA = """
      {
        "title": "Forest",
        "type": "object",
        "properties": {"tree": {"$ref": "#/$defs/Node"}},
        "$defs": {
          "Node": {"type": "object", "properties": {"name": {"type": "string"}, "children": {"type": "array", "items": {"$ref": "#/$defs/Node"}}}}
        }
      }
      """;

  // RichNode has no Java class and is merged into Node. It reaches itself through children, and its incompatible field (extra) comes after that reference.
  static final String RECURSIVE_MERGED_MEMBER_SCHEMA = """
      {
        "title": "Doc",
        "type": "object",
        "properties": {"nodes": {"type": "array", "items": {"anyOf": [{"$ref": "#/$defs/RichNode"}, {"$ref": "#/$defs/Node"}]}}},
        "$defs": {
          "Node": {"type": "object", "properties": {"name": {"type": "string"}}},
          "RichNode": {"type": "object", "properties": {
            "name": {"type": "string"},
            "children": {"type": "array", "items": {"$ref": "#/$defs/RichNode"}},
            "extra": {"type": "integer"}
          }}
        }
      }
      """;

  // The same, as a cycle through two merged pairs: RichA reaches RichB, which reaches RichA again, and RichA's incompatible field (bad) comes last.
  static final String RECURSIVE_MERGED_CYCLE_SCHEMA = """
      {
        "title": "Doc",
        "type": "object",
        "properties": {"items": {"type": "array", "items": {"anyOf": [{"$ref": "#/$defs/RichA"}, {"$ref": "#/$defs/A"}]}}},
        "$defs": {
          "A": {"type": "object", "properties": {"name": {"type": "string"}}},
          "B": {"type": "object", "properties": {"name": {"type": "string"}}},
          "RichA": {"type": "object", "properties": {
            "name": {"type": "string"},
            "link": {"$ref": "#/$defs/RichB"},
            "bad": {"type": "integer"}
          }},
          "RichB": {"type": "object", "properties": {
            "name": {"type": "string"},
            "back": {"$ref": "#/$defs/RichA"}
          }}
        }
      }
      """;

  // The same cycle without the incompatible field, so both pairs are absorbed.
  static final String RECURSIVE_MERGED_CYCLE_COMPATIBLE_SCHEMA = RECURSIVE_MERGED_CYCLE_SCHEMA.replace("\"bad\": {\"type\": \"integer\"}", "\"bad\": {\"type\": \"string\"}");

  // RichCell holds null items in tags; Cell doesn't have the property.
  static final String MERGED_CONTENT_NULLS_SCHEMA = """
      {
        "title": "Table",
        "type": "object",
        "properties": {"cells": {"type": "array", "items": {"anyOf": [{"$ref": "#/$defs/RichCell"}, {"$ref": "#/$defs/Cell"}]}}},
        "$defs": {
          "Cell": {"type": "object", "properties": {"text": {"type": "string"}}},
          "RichCell": {"type": "object", "properties": {
            "text": {"type": "string"},
            "tags": {"type": "array", "items": {"anyOf": [{"type": "string"}, {"type": "null"}]}}
          }}
        }
      }
      """;

  // Cell has the same tags property, so a shared problem is reported once, for Cell.
  static final String MERGED_SHARED_CONTENT_NULLS_SCHEMA = MERGED_CONTENT_NULLS_SCHEMA.replace(
      "\"Cell\": {\"type\": \"object\", \"properties\": {\"text\": {\"type\": \"string\"}}}", "\"Cell\": {\"type\": \"object\", \"properties\": {\"text\": {\"type\": \"string\"}, \"tags\": {\"type\": \"array\", \"items\": {\"anyOf\": [{\"type\": \"string\"}, {\"type\": \"null\"}]}}}}");

  static final String NULLS_SCHEMA = """
      {
        "title": "Doc",
        "type": "object",
        "properties": {
          "pages": {"anyOf": [{"type": "object", "additionalProperties": {"$ref": "#/$defs/Page"}}, {"type": "null"}]},
          "groups": {"anyOf": [{"type": "array", "items": {"type": "string"}}, {"type": "null"}]},
          "tags": {"anyOf": [{"type": "array", "items": {"type": "string"}}, {"type": "null"}]}
        },
        "$defs": {
          "Page": {"type": "object", "properties": {"page_no": {"type": "integer"}}}
        }
      }
      """;

  static final String CONTENT_NULLS_SCHEMA = """
      {
        "title": "Doc",
        "type": "object",
        "properties": {
          "rejecting": {"type": "array", "items": {"anyOf": [{"type": "string"}, {"type": "null"}]}},
          "accepting": {"type": "array", "items": {"anyOf": [{"type": "string"}, {"type": "null"}]}},
          "values": {"type": "object", "additionalProperties": {"anyOf": [{"type": "string"}, {"type": "null"}]}}
        }
      }
      """;

  // docling-core no longer declares TableData.grid, so the generator adds no read-only grid and Java's grid is Java-only.
  static final String GRID_REMOVED_SCHEMA = """
      {
        "title": "Doc",
        "type": "object",
        "properties": {
          "table": {"$ref": "#/$defs/TableData"}
        },
        "$defs": {
          "TableData": {"type": "object", "properties": {"num_rows": {"type": "integer"}}}
        }
      }
      """;

  static final String IMPLIED_DISCRIMINATOR_SCHEMA = """
      {
        "title": "Doc",
        "type": "object",
        "properties": {
          "texts": {"type": "array", "items": {"anyOf": [{"$ref": "#/$defs/TitleItem"}, {"$ref": "#/$defs/TextItem"}]}},
          "groups": {"type": "array", "items": {"anyOf": [{"$ref": "#/$defs/ListGroup"}, {"$ref": "#/$defs/GroupItem"}]}}
        },
        "$defs": {
          "TitleItem": {"type": "object", "properties": {"label": {"const": "title", "type": "string"}}},
          "TextItem": {"type": "object", "properties": {"label": {"enum": ["text", "caption", "table"], "type": "string"}}},
          "ListGroup": {"type": "object", "properties": {"label": {"const": "list", "type": "string"}}},
          "GroupItem": {"type": "object", "properties": {"label": {"enum": ["chapter", "section"], "type": "string"}}}
        }
      }
      """;

  static final String TUPLE_SCHEMA = """
      {
        "title": "Page",
        "type": "object",
        "properties": {
          "size": {"type": "array", "prefixItems": [{"type": "number"}, {"type": "number"}], "minItems": 2, "maxItems": 2},
          "charspan": {"type": "array", "prefixItems": [{"type": "integer"}, {"type": "integer"}], "minItems": 2, "maxItems": 2}
        }
      }
      """;

  static final String OPEN_TYPES_SCHEMA = """
      {
        "title": "Doc",
        "type": "object",
        "properties": {
          "built": {"$ref": "#/$defs/BuiltMeta"},
          "scoped": {"$ref": "#/$defs/ScopedMeta"},
          "write_less": {"$ref": "#/$defs/WriteLessMeta"}
        },
        "$defs": {
          "BuiltMeta": {"type": "object", "additionalProperties": true, "properties": {"summary": {"type": "string"}}},
          "ScopedMeta": {"type": "object", "additionalProperties": true, "properties": {"summary": {"type": "string"}}},
          "WriteLessMeta": {"type": "object", "additionalProperties": true, "properties": {"summary": {"type": "string"}}}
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

      @JsonAnyGetter
      Map<String, Object> extra() {
        return this.extra;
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

  static final class RecursiveMerge {
    static final class Forest {
      @JsonProperty("tree")
      Tree tree;
    }

    static final class Tree {
      @JsonProperty("name")
      String name;

      @JsonProperty("children")
      List<Tree> children;
    }
  }

  static final class NullHandling {
    static final class Doc {
      @JsonProperty("pages")
      Map<String, Page> pages;

      @JsonProperty("groups")
      @JsonSetter(nulls = Nulls.AS_EMPTY)
      List<String> groups;

      @JsonProperty("tags")
      @Nullable
      List<String> tags;
    }

    static final class Page {
      @JsonProperty("page_no")
      @Nullable
      Integer pageNo;
    }
  }

  static final class ImpliedDiscriminator {
    static final class Doc {
      @JsonProperty("texts")
      List<BaseTextItem> texts;

      @JsonProperty("groups")
      List<GroupItem> groups;
    }

    // No mapping for "table", and "title" goes to TextItem although TitleItem exists.
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "label", visible = true)
    @JsonSubTypes({
        @JsonSubTypes.Type(value = TextItem.class, names = {
            "text",
            "caption",
            "title"
        }),
        @JsonSubTypes.Type(value = TitleItem.class, name = "heading")
    })
    sealed interface BaseTextItem permits TitleItem, TextItem {
    }

    static final class TitleItem implements BaseTextItem {
      @JsonProperty("label")
      String label;
    }

    static final class TextItem implements BaseTextItem {
      @JsonProperty("label")
      String label;
    }

    // The group labels without a mapping of their own fall back to defaultImpl.
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "label", visible = true, defaultImpl = GroupItem.class)
    @JsonSubTypes({
        @JsonSubTypes.Type(value = ListGroup.class, name = "list")
    })
    static class GroupItem {
      @JsonProperty("label")
      String label;
    }

    static final class ListGroup extends GroupItem {
    }
  }

  static final class Tuples {
    static final class Page {
      @JsonProperty("size")
      Size size;

      @JsonProperty("charspan")
      List<Integer> charspan;
    }

    static final class Size {
      @JsonProperty("width")
      double width;

      @JsonProperty("height")
      double height;
    }
  }

  static final class OpenTypes {
    static final class Doc {
      @JsonProperty("built")
      BuiltMeta built;

      @JsonProperty("scoped")
      ScopedMeta scoped;

      @JsonProperty("write_less")
      WriteLessMeta writeLess;
    }

    // Reads extras through its builder and writes them back out.
    @JsonDeserialize(builder = BuiltMeta.Builder.class)
    static final class BuiltMeta {
      @JsonProperty("summary")
      final String summary;

      private final Map<String, Object> extra;

      private BuiltMeta(Builder builder) {
        this.summary = builder.summary;
        this.extra = builder.extra;
      }

      @JsonAnyGetter
      Map<String, Object> extra() {
        return this.extra;
      }

      @JsonPOJOBuilder(withPrefix = "")
      static final class Builder {
        private String summary;
        private final Map<String, Object> extra = new LinkedHashMap<>();

        @JsonProperty("summary")
        Builder summary(String summary) {
          this.summary = summary;
          return this;
        }

        @JsonAnySetter
        Builder extra(String key, Object value) {
          this.extra.put(key, value);
          return this;
        }

        BuiltMeta build() {
          return new BuiltMeta(this);
        }
      }
    }

    // The @JsonAnySetter belongs to an unrelated nested class.
    static final class ScopedMeta {
      @JsonProperty("summary")
      String summary;

      static final class Unrelated {
        @JsonAnySetter
        void set(String key, Object value) {
        }
      }
    }

    // Reads extras but can't write them back.
    static final class WriteLessMeta {
      @JsonProperty("summary")
      String summary;

      private final Map<String, Object> extra = new HashMap<>();

      @JsonAnySetter
      void set(String key, Object value) {
        this.extra.put(key, value);
      }
    }
  }

  // Null handling that isn't on the property itself: on the builder method Jackson reads through, or in the mapper's configuration.
  static final class BuilderNullHandling {
    @JsonDeserialize(builder = Doc.Builder.class)
    static final class Doc {
      private final Map<String, NullHandling.Page> pages;
      private final List<String> groups;

      private Doc(Builder builder) {
        this.pages = builder.pages;
        this.groups = builder.groups;
      }

      @JsonProperty("pages")
      Map<String, NullHandling.Page> pages() {
        return this.pages;
      }

      @JsonProperty("groups")
      List<String> groups() {
        return this.groups;
      }

      @JsonPOJOBuilder(withPrefix = "")
      static final class Builder {
        private Map<String, NullHandling.Page> pages;
        private List<String> groups;

        @JsonProperty("pages")
        Builder pages(Map<String, NullHandling.Page> pages) {
          this.pages = pages;
          return this;
        }

        @JsonProperty("groups")
        @JsonSetter(nulls = Nulls.AS_EMPTY)
        Builder groups(List<String> groups) {
          this.groups = groups;
          return this;
        }

        Doc build() {
          return new Doc(this);
        }
      }
    }
  }

  // Null items or values: rejected where contentNulls = FAIL, kept where Jackson's default applies.
  static final class ContentNulls {
    static final class Doc {
      @JsonProperty("rejecting")
      @JsonSetter(contentNulls = Nulls.FAIL)
      List<String> rejecting;

      @JsonProperty("accepting")
      List<String> accepting;

      @JsonProperty("values")
      @JsonSetter(contentNulls = Nulls.FAIL)
      Map<String, String> values;
    }
  }

  static final class GridRemoved {
    static final class Doc {
      @JsonProperty("table")
      TableData table;
    }

    static final class TableData {
      @JsonProperty("num_rows")
      int numRows;

      @JsonProperty("grid")
      List<List<String>> grid;
    }
  }

  static final class RecursiveMergedMember {
    static final class Doc {
      @JsonProperty("nodes")
      List<Node> nodes;
    }

    // children and extra are in RichNode but not in the schema's Node, so they are Java-only unless RichNode is absorbed. extra is a String here.
    static final class Node {
      @JsonProperty("name")
      String name;

      @JsonProperty("children")
      List<Node> children;

      @JsonProperty("extra")
      String extra;
    }
  }

  static final class RecursiveMergedCycle {
    static final class Doc {
      @JsonProperty("items")
      List<A> items;
    }

    // link and bad are in RichA only; back is in RichB only. Java's bad is a String.
    static final class A {
      @JsonProperty("name")
      String name;

      @JsonProperty("link")
      B link;

      @JsonProperty("bad")
      String bad;
    }

    static final class B {
      @JsonProperty("name")
      String name;

      @JsonProperty("back")
      A back;
    }
  }

  static final class MergedContentNulls {
    static final class Table {
      @JsonProperty("cells")
      List<Cell> cells;
    }

    static final class Cell {
      @JsonProperty("text")
      String text;

      @JsonProperty("tags")
      @JsonSetter(contentNulls = Nulls.FAIL)
      List<String> tags;
    }

    static final class LenientTable {
      @JsonProperty("cells")
      List<LenientCell> cells;
    }

    static final class LenientCell {
      @JsonProperty("text")
      String text;

      @JsonProperty("tags")
      List<String> tags;
    }
  }
}
