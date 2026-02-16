package org.opentripplanner.routing.algorithm.raptoradapter.router.externalraptor;

import java.util.List;

/**
 * A journey returned by the external RAPTOR engine. This is a simple data transfer object
 * that mirrors the JSON output format of the stunt-netex-rangeraptor planner.
 */
public record ExternalJourney(
  String departure,
  String arrival,
  int transfers,
  List<ExternalLeg> legs
) {}
