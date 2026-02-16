package org.opentripplanner.routing.algorithm.raptoradapter.router.externalraptor;

/**
 * Exception thrown when the external RAPTOR engine fails, times out,
 * or returns unparseable output.
 */
public class ExternalRaptorException extends RuntimeException {

  public ExternalRaptorException(String message) {
    super(message);
  }

  public ExternalRaptorException(String message, Throwable cause) {
    super(message, cause);
  }
}
