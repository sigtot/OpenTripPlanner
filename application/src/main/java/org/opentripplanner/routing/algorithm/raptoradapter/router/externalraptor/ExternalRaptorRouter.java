package org.opentripplanner.routing.algorithm.raptoradapter.router.externalraptor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Interface for routing via an external RAPTOR engine. Implementations may use different IPC
 * mechanisms (CLI subprocess, gRPC, HTTP, etc.) to communicate with the engine.
 * <p>
 * The interface is deliberately simple: it takes origin/destination stop IDs (NSR format),
 * a date, and departure time, and returns a list of journeys in a transport-agnostic format.
 * The caller is responsible for mapping these results back to OTP domain objects.
 */
public interface ExternalRaptorRouter {

  /**
   * Query the external RAPTOR engine for journeys between two stop places.
   *
   * @param fromStopId  origin stop ID in NSR format (e.g. "NSR:StopPlace:59872")
   * @param toStopId    destination stop ID in NSR format (e.g. "NSR:StopPlace:6503")
   * @param date        travel date
   * @param time        earliest departure time
   * @return list of journeys found by the external engine
   * @throws ExternalRaptorException if the external engine fails or times out
   */
  List<ExternalJourney> route(
    String fromStopId,
    String toStopId,
    LocalDate date,
    LocalTime time
  ) throws ExternalRaptorException;
}
