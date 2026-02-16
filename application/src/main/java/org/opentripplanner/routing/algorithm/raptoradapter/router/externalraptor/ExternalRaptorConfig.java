package org.opentripplanner.routing.algorithm.raptoradapter.router.externalraptor;

/**
 * Configuration for an external RAPTOR routing engine. The external engine handles range-raptor
 * queries, while the built-in OTP raptor is still used for heuristics (e.g. earliest arrival time)
 * that the external engine does not support.
 *
 * @param enabled       whether external raptor routing is enabled
 * @param binaryPath    path to the external raptor-planner executable
 * @param dataPath      path to the compiled raptor.bin data file
 * @param feedId        the NeTEx feed ID used in OTP (e.g. "RB") to resolve stop IDs
 * @param timeoutMillis maximum time to wait for the external process (in milliseconds)
 */
public record ExternalRaptorConfig(
  boolean enabled,
  String binaryPath,
  String dataPath,
  String feedId,
  long timeoutMillis
) {
  public static final ExternalRaptorConfig DISABLED = new ExternalRaptorConfig(
    false,
    "",
    "",
    "",
    10_000
  );
}
