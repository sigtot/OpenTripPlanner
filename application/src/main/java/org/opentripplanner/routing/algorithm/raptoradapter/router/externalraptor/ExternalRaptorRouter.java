package org.opentripplanner.routing.algorithm.raptoradapter.router.externalraptor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import javax.annotation.Nullable;

/**
 * Interface for routing via an external RAPTOR engine. Implementations may use different IPC
 * mechanisms (CLI subprocess, gRPC, HTTP, etc.) to communicate with the engine.
 * <p>
 * The interface supports both stop ID and coordinate-based origin/destination. When both
 * a stop ID and coordinate are provided, the implementation may use whichever is appropriate.
 * The caller is responsible for mapping results back to OTP domain objects.
 */
public interface ExternalRaptorRouter {

  /**
   * Query the external RAPTOR engine for journeys.
   *
   * @param fromStopId  origin stop ID in NSR format, or null if using coordinates
   * @param fromCoord   origin coordinate as "lat,lon", or null if using stop ID
   * @param toStopId    destination stop ID in NSR format, or null if using coordinates
   * @param toCoord     destination coordinate as "lat,lon", or null if using stop ID
   * @param date        travel date
   * @param time        earliest departure time
   * @return list of journeys found by the external engine
   * @throws ExternalRaptorException if the external engine fails or times out
   */
  List<ExternalJourney> route(
    @Nullable String fromStopId,
    @Nullable String fromCoord,
    @Nullable String toStopId,
    @Nullable String toCoord,
    LocalDate date,
    LocalTime time
  ) throws ExternalRaptorException;
}
