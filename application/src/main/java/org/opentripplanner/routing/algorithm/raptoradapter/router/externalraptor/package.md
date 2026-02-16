# External Raptor Adapter

This package provides an adapter layer that allows OTP to delegate range-raptor
transit routing to an external engine via a configurable interface.

## Architecture

The design follows the Strategy pattern with the IPC mechanism hidden behind
the `ExternalRaptorRouter` interface:

- **`ExternalRaptorRouter`** - Interface for external raptor routing, designed
  to be implementable by both CLI subprocess and gRPC client.
- **`CliExternalRaptorRouter`** - CLI subprocess implementation that invokes an
  external binary (e.g., `raptor-planner`) and parses JSON output.
- **`ExternalRaptorResponseMapper`** - Maps external engine results to OTP
  `Itinerary` objects, resolving NSR stop IDs to `StopLocation` via the
  transit service.
- **`ExternalTransitLeg`** - Represents a transit leg from the external engine
  (no full trip/pattern information available).

## Configuration

Add to `router-config.json`:

```json
{
  "externalRaptor": {
    "enabled": true,
    "binaryPath": "/path/to/raptor-planner",
    "dataPath": "/path/to/raptor.bin",
    "feedId": "RB",
    "timeoutMillis": 10000
  }
}
```

## Behavior

- External raptor is only used when both origin and destination are specified
  as stop IDs (not coordinates).
- On any failure, OTP gracefully falls back to the built-in raptor engine.
- The built-in raptor continues to handle heuristic searches and access/egress.
