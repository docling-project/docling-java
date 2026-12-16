package ai.docling.client.tester.parity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ai.docling.client.tester.parity.domain.SchemaType.AnyValue;
import ai.docling.client.tester.parity.domain.SchemaType.ArrayOf;
import ai.docling.client.tester.parity.domain.SchemaType.Const;
import ai.docling.client.tester.parity.domain.SchemaType.Discriminator;
import ai.docling.client.tester.parity.domain.SchemaType.InlineEnum;
import ai.docling.client.tester.parity.domain.SchemaType.MapOf;
import ai.docling.client.tester.parity.domain.SchemaType.NullableOf;
import ai.docling.client.tester.parity.domain.SchemaType.Parsed;
import ai.docling.client.tester.parity.domain.SchemaType.Ref;
import ai.docling.client.tester.parity.domain.SchemaType.Scalar;
import ai.docling.client.tester.parity.domain.SchemaType.Tuple;
import ai.docling.client.tester.parity.domain.SchemaType.Union;

class SchemaTypeTests {
  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  @Test
  void parsesReferencesAndScalars() {
    assertThat(parse("{\"$ref\": \"#/$defs/RefItem\"}")).isEqualTo(new Parsed(new Ref("RefItem"), false));
    assertThat(parse("{\"type\": \"integer\", \"minimum\": 0}")).isEqualTo(new Parsed(new Scalar("integer"), false));
    assertThat(parse("{\"title\": \"Anything\"}")).isEqualTo(new Parsed(new AnyValue(), false));
  }

  @Test
  void treatsAnUnionWithNullAsANullableType() {
    var parsed = parse("{\"anyOf\": [{\"$ref\": \"#/$defs/BoundingBox\"}, {\"type\": \"null\"}], \"default\": null}");

    assertThat(parsed).isEqualTo(new Parsed(new Ref("BoundingBox"), true));
    assertThat(parsed.describe()).isEqualTo("BoundingBox | null");
  }

  @Test
  void collapsesStringsThatDifferOnlyInFormat() {
    var parsed = parse("""
        {"anyOf": [{"format": "uri", "minLength": 1, "type": "string"}, {"format": "path", "type": "string"}, {"type": "null"}]}
        """);

    assertThat(parsed).isEqualTo(new Parsed(new Scalar("string"), true));
  }

  @Test
  void keepsTheDiscriminatorOfAnArrayOfUnions() {
    var parsed = parse("""
        {
          "type": "array",
          "items": {
            "discriminator": {"propertyName": "kind", "mapping": {"misc": "#/$defs/MiscAnnotation", "description": "#/$defs/DescriptionAnnotation"}},
            "oneOf": [{"$ref": "#/$defs/DescriptionAnnotation"}, {"$ref": "#/$defs/MiscAnnotation"}]
          }
        }
        """);

    assertThat(parsed.type())
        .isEqualTo(new ArrayOf(new Union(
            List.of(new Ref("DescriptionAnnotation"), new Ref("MiscAnnotation")), new Discriminator("kind", Map
                .of("description", "DescriptionAnnotation", "misc", "MiscAnnotation")))));
    assertThat(((Union) ((ArrayOf) parsed.type()).items()).discriminator().mapping().keySet())
        .containsExactly("description", "misc");
    assertThat(parsed.describe()).isEqualTo("array<DescriptionAnnotation | MiscAnnotation>");
  }

  @Test
  void parsesLiteralsTuplesAndDictionaries() {
    assertThat(parse("{\"const\": \"track\", \"default\": \"track\", \"type\": \"string\"}").type()).isEqualTo(new Const("track", "string"));
    assertThat(parse("{\"enum\": [\"read_only\", \"fillable\"], \"type\": \"string\"}").type())
        .isEqualTo(new InlineEnum(List.of(new Const("read_only", "string"), new Const("fillable", "string"))));
    assertThat(parse("{\"type\": \"array\", \"prefixItems\": [{\"type\": \"integer\"}, {\"type\": \"integer\"}], \"minItems\": 2, \"maxItems\": 2}").type())
        .isEqualTo(new Tuple(List.of(new Scalar("integer"), new Scalar("integer"))));
    assertThat(parse("{\"type\": \"object\", \"additionalProperties\": {\"type\": \"number\"}}").type()).isEqualTo(new MapOf(new Scalar("number")));
    assertThat(parse("{\"type\": \"object\"}").describe()).isEqualTo("map<string, any>");
  }

  @Test
  void keepsTheJsonTypeOfEachEnumLiteral() {
    assertThat(parse("""
        {"enum":[1,2.5,true,"1"]}
        """).type())
        .isEqualTo(new InlineEnum(List.of(new Const("1", "integer"), new Const("2.5", "number"), new Const("true", "boolean"), new Const("1", "string"))));
  }

  @Test
  void keepsWhetherArrayItemsMayBeNull() {
    assertThat(parse("{\"type\": \"array\", \"items\": {\"type\": \"string\"}}").type()).isEqualTo(new ArrayOf(new Scalar("string")));
    assertThat(parse("{\"type\": \"array\", \"items\": {\"anyOf\": [{\"type\": \"string\"}, {\"type\": \"null\"}]}}"))
        .isEqualTo(new Parsed(new ArrayOf(new NullableOf(new Scalar("string"))), false))
        .extracting(Parsed::describe)
        .isEqualTo("array<string | null>");
  }

  @Test
  void keepsWhetherMapValuesMayBeNull() {
    assertThat(parse("{\"type\": \"object\", \"additionalProperties\": {\"type\": \"number\"}}").type()).isEqualTo(new MapOf(new Scalar("number")));
    assertThat(parse("{\"type\": \"object\", \"additionalProperties\": {\"anyOf\": [{\"type\": \"number\"}, {\"type\": \"null\"}]}}").type())
        .isEqualTo(new MapOf(new NullableOf(new Scalar("number"))));
  }

  @Test
  void keepsWhetherTuplePositionsMayBeNull() {
    assertThat(parse("""
        {"type": "array", "prefixItems": [{"type": "integer"}, {"anyOf": [{"type": "integer"}, {"type": "null"}]}]}
        """).type())
        .isEqualTo(new Tuple(List.of(new Scalar("integer"), new NullableOf(new Scalar("integer")))));
  }

  @Test
  void parsesAListOfTypes() {
    assertThat(parse("{\"type\": [\"string\", \"null\"]}")).isEqualTo(new Parsed(new Scalar("string"), true));
    assertThat(parse("{\"type\": [\"string\", \"integer\"]}").describe()).isEqualTo("string | integer");
  }

  @Test
  void rejectsReferencesOutsideDefs() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> parse("{\"$ref\": \"https://example.com/schema.json\"}"))
        .withMessageContaining("https://example.com/schema.json");
  }

  private static Parsed parse(String json) {
    return SchemaType.parse(MAPPER.readTree(json));
  }
}
