package ai.docling.client.tester.parity.service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import jakarta.enterprise.context.ApplicationScoped;

import org.jspecify.annotations.Nullable;

import ai.docling.client.tester.parity.domain.DifferenceCategory;
import ai.docling.client.tester.parity.domain.ModelDifference;
import ai.docling.client.tester.parity.domain.ModelParityReport;
import ai.docling.core.DoclingDocument;

/**
 * Saves a completed model parity report as JSON and reads it back, so the report can be published without comparing the model again.
 * <p>
 * Reading validates the whole file first: a missing, empty or malformed result, a missing {@code differences} array or counts that don't match the
 * differences are rejected rather than read as a clean report.
 */
@ApplicationScoped
public class ModelParityResults {
  private final JsonMapper mapper;
  private final ObjectReader reader;

  /**
   * Creates the reader and writer of saved results.
   *
   * @param mapper the mapper used to write and read the JSON
   */
  public ModelParityResults(JsonMapper mapper) {
    this.mapper = mapper;
    this.reader = mapper.reader()
        .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
  }

  /**
   * Writes a report as JSON. Parent directories are created.
   *
   * @param report the report
   * @param file the file to write
   * @throws IOException if the file can't be written
   */
  public void write(ModelParityReport report, Path file) throws IOException {
    var root = this.mapper.createObjectNode();
    root.put("doclingCoreVersion", report.doclingCoreVersion());
    root.put("schemaVersion", report.schemaVersion());
    root.put("javaModel", report.javaModel());
    root.put("driftCount", report.drift().size());
    root.put("noteCount", report.notes().size());
    var differences = root.putArray("differences");

    for (var difference : report.differences()) {
      differences.addObject()
          .put("category", difference.category().name())
          .put("type", difference.type())
          .put("property", difference.property())
          .put("schema", difference.schema())
          .put("java", difference.java());
    }

    var parent = file.toAbsolutePath().getParent();

    if (parent != null) {
      Files.createDirectories(parent);
    }

    Files.writeString(file, this.mapper.writerWithDefaultPrettyPrinter().writeValueAsString(root), StandardCharsets.UTF_8);
  }

  /**
   * Reads and validates a saved report.
   *
   * @param file the file written by {@link #write(ModelParityReport, Path)}
   * @return the report
   * @throws IOException if the file can't be read
   * @throws IllegalArgumentException if the file is missing, empty or not a complete saved report
   */
  public ModelParityReport read(Path file) throws IOException {
    if (!Files.isRegularFile(file)) {
      throw new IllegalArgumentException("The model parity result %s doesn't exist".formatted(file));
    }

    var text = Files.readString(file, StandardCharsets.UTF_8);

    if (text.isBlank()) {
      throw new IllegalArgumentException("The model parity result %s is empty".formatted(file));
    }

    JsonNode root;

    try {
      root = this.reader.readTree(text);
    }
    catch (JacksonException e) {
      throw new IllegalArgumentException("The model parity result %s isn't valid JSON: %s".formatted(file, e.getOriginalMessage()), e);
    }

    if ((root == null) || !root.isObject()) {
      throw new IllegalArgumentException("The model parity result %s isn't a JSON object".formatted(file));
    }

    var javaModel = requiredString(file, root, "javaModel");

    if (!DoclingDocument.class.getName().equals(javaModel)) {
      throw new IllegalArgumentException("The model parity result %s is for a different model: %s".formatted(file, javaModel));
    }

    var differencesNode = root.get("differences");

    if ((differencesNode == null) || !differencesNode.isArray()) {
      throw new IllegalArgumentException("The model parity result %s has no differences array".formatted(file));
    }

    var differences = new ArrayList<ModelDifference>();

    for (var node : differencesNode) {
      if (!node.isObject()) {
        throw new IllegalArgumentException("The model parity result %s has a difference that isn't an object".formatted(file));
      }

      var category = readCategory(file, requiredString(file, node, "category"));
      var type = requiredString(file, node, "type");
      var property = optionalString(file, node, "property");
      var schema = requiredString(file, node, "schema");
      var java = requiredString(file, node, "java");
      differences.add(new ModelDifference(category, type, property, schema, java));
    }

    var version = requiredString(file, root, "doclingCoreVersion");
    var schemaVersion = optionalString(file, root, "schemaVersion");
    var report = new ModelParityReport(version, schemaVersion, javaModel, differences);
    checkCount(file, root, "driftCount", report.drift().size());
    checkCount(file, root, "noteCount", report.notes().size());

    return report;
  }

  private static DifferenceCategory readCategory(Path file, String name) {
    try {
      return DifferenceCategory.valueOf(name);
    }
    catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("The model parity result %s has an unknown category '%s'".formatted(file, name), e);
    }
  }

  private static void checkCount(Path file, JsonNode root, String field, int actual) {
    var count = root.get(field);

    if ((count == null) || !count.isIntegralNumber() || !count.canConvertToInt() || (count.asInt() != actual)) {
      throw new IllegalArgumentException("The model parity result %s has a missing or wrong %s".formatted(file, field));
    }
  }

  private static String requiredString(Path file, JsonNode node, String field) {
    var value = node.get(field);

    if ((value == null) || !value.isString() || value.asString().isBlank()) {
      throw new IllegalArgumentException("The model parity result %s has no %s".formatted(file, field));
    }

    return value.asString();
  }

  private static @Nullable String optionalString(Path file, JsonNode node, String field) {
    var value = node.get(field);

    if ((value == null) || value.isNull()) {
      return null;
    }
    else if (!value.isString()) {
      throw new IllegalArgumentException("The model parity result %s has a %s that isn't a string".formatted(file, field));
    }

    return value.asString();
  }
}
