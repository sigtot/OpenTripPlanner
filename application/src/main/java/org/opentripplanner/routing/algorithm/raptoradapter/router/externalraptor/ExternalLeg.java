package org.opentripplanner.routing.algorithm.raptoradapter.router.externalraptor;

import com.fasterxml.jackson.annotation.JsonProperty;
import javax.annotation.Nullable;

/**
 * A single leg of a journey returned by the external RAPTOR engine.
 * Maps directly to the JSON output of stunt-netex-rangeraptor.
 */
public record ExternalLeg(
  @JsonProperty("type") String legType,
  @JsonProperty("line_id") @Nullable String lineId,
  @JsonProperty("from_stop_id") String fromStopId,
  @JsonProperty("from_stop_name") String fromStopName,
  @JsonProperty("to_stop_id") String toStopId,
  @JsonProperty("to_stop_name") String toStopName,
  @Nullable String departure,
  @Nullable String arrival,
  @JsonProperty("duration_seconds") int durationSeconds
) {
  public boolean isTransit() {
    return "transit".equals(legType);
  }

  public boolean isWalk() {
    return "walk".equals(legType);
  }
}
