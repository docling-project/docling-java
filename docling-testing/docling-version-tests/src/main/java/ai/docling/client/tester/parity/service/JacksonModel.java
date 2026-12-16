package ai.docling.client.tester.parity.service;

import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.PropertyMetadata;
import tools.jackson.databind.introspect.BeanPropertyDefinition;
import tools.jackson.databind.json.JsonMapper;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.Nulls;

// Keep the cache scoped to one comparison. Jackson can read through a builder and write through the model itself.
final class JacksonModel {
  private final JsonMapper mapper;
  private final Map<Class<?>, ModelType> types = new HashMap<>();

  JacksonModel(JsonMapper mapper) {
    this.mapper = mapper;
  }

  ModelType inspect(Class<?> type) {
    return this.types.computeIfAbsent(type, this::inspectType);
  }

  private ModelType inspectType(Class<?> type) {
    var javaType = this.mapper.constructType(type);
    var output = serializationDescription(javaType);
    var input = deserializationDescription(javaType);
    var writable = input.findProperties()
        .stream()
        .filter(BeanPropertyDefinition::couldDeserialize)
        .collect(Collectors.toMap(BeanPropertyDefinition::getName, Function.identity()));

    var properties = new TreeMap<String, Property>();

    for (var accessor : output.findProperties()) {
      if (accessor.couldSerialize()) {
        var name = accessor.getName();
        var mutator = writable.get(name);
        var metadata = (mutator == null) ? PropertyMetadata.STD_OPTIONAL : mutator.getMetadata();
        properties.put(name, new Property(accessor.getPrimaryType(), isNullable(accessor), mutator != null, metadata));
      }
    }

    return new ModelType(Collections.unmodifiableMap(properties), input.findAnySetterAccessor() != null, output.findAnyGetter() != null);
  }

  private BeanDescription serializationDescription(JavaType type) {
    var config = this.mapper.serializationConfig();
    var introspector = config.classIntrospectorInstance()
        .forOperation(config);
    return introspector.introspectForSerialization(type, introspector.introspectClassAnnotations(type));
  }

  private BeanDescription deserializationDescription(JavaType type) {
    var config = this.mapper.deserializationConfig();
    var introspector = config.classIntrospectorInstance()
        .forOperation(config);
    var annotations = introspector.introspectClassAnnotations(type);
    var description = introspector.introspectForDeserialization(type, annotations);
    var builder = config.getAnnotationIntrospector()
        .findPOJOBuilder(config, annotations);

    if (builder == null) {
      return description;
    }
    else {
      return introspector.introspectForDeserializationWithBuilder(this.mapper.constructType(builder), description);
    }
  }

  private static boolean isNullable(BeanPropertyDefinition property) {
    if (property.getPrimaryType().isPrimitive()) {
      return false;
    }
    else if (property.getField() != null) {
      return property.getField()
          .getAnnotated()
          .getAnnotatedType()
          .isAnnotationPresent(Nullable.class);
    }
    else {
      return (property.getGetter() != null) && property.getGetter()
          .getAnnotated()
          .getAnnotatedReturnType()
          .isAnnotationPresent(Nullable.class);
    }
  }

  record ModelType(
      Map<String, Property> properties,
      boolean hasAnySetter,
      boolean hasAnyGetter) {
    boolean canReadProperty(String name) {
      var property = this.properties.get(name);
      return (property != null) && property.isWritable();
    }

  }

  record Property(
      JavaType type,
      boolean isNullable,
      boolean isWritable,
      PropertyMetadata metadata) {
    boolean rejectsNullContent() {
      return this.metadata.getContentNulls() == Nulls.FAIL;
    }

    boolean replacesNull() {
      var nulls = this.metadata.getValueNulls();
      return (nulls == Nulls.AS_EMPTY) || (nulls == Nulls.SKIP);
    }
  }
}
