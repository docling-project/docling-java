package ai.docling.serve.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.io.StringWriter;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;

import ai.docling.serve.api.serialization.DurationSerializationFormat;
import ai.docling.serve.api.serialization.Jackson2DurationSerializer;
import ai.docling.serve.api.serialization.Jackson3DurationSerializer;

/**
 * Tests {@link Jackson2DurationSerializer} and {@link Jackson3DurationSerializer}. Every case runs
 * against both, because the two classes implement the same conversion separately.
 */
class DurationSerializationTests {
  private static final Duration ONE_DAY = Duration.ofDays(1);
  private static final Timeouts TWO_HOUR_TIMEOUTS = new Timeouts(Duration.ofHours(2), Duration.ofHours(2));

  @ParameterizedTest
  @MethodSource("oneDayInEachUnit")
  void jackson2WritesDurationInGivenUnit(ChronoUnit unit, String expected) throws Exception {
    var module = new SimpleModule().addSerializer(Duration.class, new Jackson2DurationSerializer(unit));
    var mapper = JsonMapper.builder().addModule(module).build();

    assertThat(mapper.writeValueAsString(ONE_DAY)).isEqualTo(expected);
  }

  @ParameterizedTest
  @MethodSource("oneDayInEachUnit")
  void jackson3WritesDurationInGivenUnit(ChronoUnit unit, String expected) {
    var module = new tools.jackson.databind.module.SimpleModule().addSerializer(Duration.class, new Jackson3DurationSerializer(unit));
    var mapper = tools.jackson.databind.json.JsonMapper.builder().addModule(module).build();

    assertThat(mapper.writeValueAsString(ONE_DAY)).isEqualTo(expected);
  }

  @Test
  void jackson2UsesUnitFromAnnotationAndSecondsWithoutIt() throws Exception {
    var mapper = JsonMapper.builder().build();

    assertThat(mapper.writeValueAsString(TWO_HOUR_TIMEOUTS)).isEqualTo("{\"inMinutes\":120,\"withoutUnit\":7200}");
  }

  @Test
  void jackson3UsesUnitFromAnnotationAndSecondsWithoutIt() {
    var mapper = tools.jackson.databind.json.JsonMapper.builder().build();

    assertThat(mapper.writeValueAsString(TWO_HOUR_TIMEOUTS)).isEqualTo("{\"inMinutes\":120,\"withoutUnit\":7200}");
  }

  // Jackson writes null fields without calling the serializer, so the null tests call it directly.
  @Test
  void jackson2WritesNullDuration() throws Exception {
    var json = new StringWriter();

    try (var generator = JsonMapper.builder().build().createGenerator(json)) {
      new Jackson2DurationSerializer().serialize(null, generator, null);
    }

    assertThat(json.toString()).isEqualTo("null");
  }

  @Test
  void jackson3WritesNullDuration() {
    var json = new StringWriter();

    try (var generator = tools.jackson.databind.json.JsonMapper.builder().build().createGenerator(json)) {
      new Jackson3DurationSerializer().serialize(null, generator, null);
    }

    assertThat(json.toString()).isEqualTo("null");
  }

  private static Stream<Arguments> oneDayInEachUnit() {
    return Stream.of(
        arguments(ChronoUnit.NANOS, "86400000000000"), arguments(ChronoUnit.MICROS, "86400000000"), arguments(ChronoUnit.MILLIS, "86400000"), arguments(ChronoUnit.SECONDS, "86400"), arguments(ChronoUnit.MINUTES, "1440"), arguments(ChronoUnit.HOURS, "24"), arguments(ChronoUnit.DAYS, "1")
    );
  }

  /**
   * Annotated for both Jackson versions, the same way as the timeout fields of the request classes.
   */
  private record Timeouts(
      @JsonSerialize(using = Jackson2DurationSerializer.class) @tools.jackson.databind.annotation.JsonSerialize(using = Jackson3DurationSerializer.class) @DurationSerializationFormat(ChronoUnit.MINUTES) Duration inMinutes,

      @JsonSerialize(using = Jackson2DurationSerializer.class) @tools.jackson.databind.annotation.JsonSerialize(using = Jackson3DurationSerializer.class) Duration withoutUnit
  ) {
  }
}
