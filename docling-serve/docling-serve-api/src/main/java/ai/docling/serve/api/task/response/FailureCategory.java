package ai.docling.serve.api.task.response;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Semantic category of a task or document failure reported by Docling Serve.
 *
 * <p>Shared by {@link TaskFailureInfo} (task scope) and document/page-scope errors.
 * Upstream documents this category as extensible, so {@link #UNKNOWN} is also the
 * default value used when an unrecognized category is encountered during
 * deserialization. This graceful fallback is enabled by default on the JSON mappers
 * used by {@code docling-serve-client}; a consumer supplying its own Jackson 2 or
 * Jackson 3 mapper must enable the equivalent "read unknown enum as default" feature
 * itself to get the same behavior instead of a hard deserialization failure.
 *
 * <ul>
 * <li>{@code POLICY}: The request violated a service policy (e.g. an unreachable or disallowed source).</li>
 * <li>{@code CAPACITY}: The service ran out of capacity while processing the task.</li>
 * <li>{@code SOURCE_UNAVAILABLE}: The source document could not be reached.</li>
 * <li>{@code TARGET_UNAVAILABLE}: The result could not be written to the requested target.</li>
 * <li>{@code TIMEOUT}: The task exceeded the allowed execution time.</li>
 * <li>{@code INTERNAL}: An internal service defect caused the failure.</li>
 * <li>{@code BACKEND_FAILURE}: A document/page-scope backend processing failure.</li>
 * <li>{@code INFERENCE_FAILURE}: A document/page-scope model inference failure.</li>
 * <li>{@code UNKNOWN}: The failure could not be categorized, including categories unrecognized by this version of the library.</li>
 * </ul>
 */
public enum FailureCategory {
  @JsonProperty("policy")
  POLICY,
  @JsonProperty("capacity")
  CAPACITY,
  @JsonProperty("source_unavailable")
  SOURCE_UNAVAILABLE,
  @JsonProperty("target_unavailable")
  TARGET_UNAVAILABLE,
  @JsonProperty("timeout")
  TIMEOUT,
  @JsonProperty("internal")
  INTERNAL,
  @JsonProperty("backend_failure")
  BACKEND_FAILURE,
  @JsonProperty("inference_failure")
  INFERENCE_FAILURE,
  @JsonProperty("unknown")
  @JsonEnumDefaultValue
  UNKNOWN;
}
