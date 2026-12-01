package ai.docling.serve.api.task.response;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Processing phase in which a task failure occurred, as reported in {@link TaskFailureInfo}.
 *
 * <ul>
 * <li>{@code ADMISSION}: The failure occurred while admitting the task (e.g. a document exceeded service limits).</li>
 * <li>{@code SOURCE_ENUMERATION}: The failure occurred while resolving or fetching the source document.</li>
 * <li>{@code EXECUTION}: The failure occurred while executing the conversion pipeline.</li>
 * <li>{@code ORCHESTRATION}: The failure occurred in task orchestration, outside a specific document-processing phase.</li>
 * <li>{@code UNKNOWN}: The phase could not be determined. Not an upstream value; added by this library as a
 * forward-compatibility fallback for phases unrecognized by this version of the library.</li>
 * </ul>
 */
public enum FailurePhase {
  @JsonProperty("admission")
  ADMISSION,
  @JsonProperty("source_enumeration")
  SOURCE_ENUMERATION,
  @JsonProperty("execution")
  EXECUTION,
  @JsonProperty("orchestration")
  ORCHESTRATION,
  @JsonProperty("unknown")
  @JsonEnumDefaultValue
  UNKNOWN;
}
