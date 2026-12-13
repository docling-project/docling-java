package ai.docling.client.tester.model.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ai.docling.client.tester.model.domain.SchemaType.AnyValue;
import ai.docling.client.tester.model.domain.SchemaType.ArrayOf;
import ai.docling.client.tester.model.domain.SchemaType.Const;
import ai.docling.client.tester.model.domain.SchemaType.Discriminator;
import ai.docling.client.tester.model.domain.SchemaType.InlineEnum;
import ai.docling.client.tester.model.domain.SchemaType.MapOf;
import ai.docling.client.tester.model.domain.SchemaType.Parsed;
import ai.docling.client.tester.model.domain.SchemaType.Ref;
import ai.docling.client.tester.model.domain.SchemaType.Scalar;
import ai.docling.client.tester.model.domain.SchemaType.Tuple;
import ai.docling.client.tester.model.domain.SchemaType.Union;

class SchemaTypeTests {
  private static final ObjectMapper MAPPER = new ObjectMapper();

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
    assertThat(parse("{\"enum\": [\"read_only\", \"fillable\"], \"type\": \"string\"}").type()).isEqualTo(new InlineEnum(List.of("read_only", "fillable")));
    assertThat(parse("{\"type\": \"array\", \"prefixItems\": [{\"type\": \"integer\"}, {\"type\": \"integer\"}], \"minItems\": 2, \"maxItems\": 2}").type())
        .isEqualTo(new Tuple(List.of(new Scalar("integer"), new Scalar("integer"))));
    assertThat(parse("{\"type\": \"object\", \"additionalProperties\": {\"type\": \"number\"}}").type()).isEqualTo(new MapOf(new Scalar("number")));
    assertThat(parse("{\"type\": \"object\"}").describe()).isEqualTo("map<string, any>");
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
    try {
      JsonNode node = MAPPER.readTree(json);

      return SchemaType.parse(node);
    }
    catch (IOException e) {
      throw new IllegalArgumentException(e);
    }
  }
}
