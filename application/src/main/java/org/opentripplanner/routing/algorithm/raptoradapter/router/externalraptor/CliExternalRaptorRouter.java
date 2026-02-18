package org.opentripplanner.routing.algorithm.raptoradapter.router.externalraptor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Calls an external RAPTOR planner via a command-line subprocess.
 * <p>
 * The external binary is expected to accept arguments like:
 * <pre>
 *   raptor-planner --data raptor.bin --from "NSR:Quay:7203" \
 *     --to "NSR:Quay:8027" --date 2026-02-16 --time 14:00
 * </pre>
 * or with coordinates:
 * <pre>
 *   raptor-planner --data raptor.bin --from-coord "59.911,10.753" \
 *     --to-coord "59.930,10.714" --date 2026-02-16 --time 14:00
 * </pre>
 * and write JSON results to stdout with diagnostic messages on stderr.
 */
public class CliExternalRaptorRouter implements ExternalRaptorRouter {

  private static final Logger LOG = LoggerFactory.getLogger(CliExternalRaptorRouter.class);
  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;
  private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

  private final String binaryPath;
  private final String dataPath;
  private final long timeoutMillis;

  public CliExternalRaptorRouter(ExternalRaptorConfig config) {
    this.binaryPath = config.binaryPath();
    this.dataPath = config.dataPath();
    this.timeoutMillis = config.timeoutMillis();
  }

  @Override
  public List<ExternalJourney> route(
    @Nullable String fromStopId,
    @Nullable String fromCoord,
    @Nullable String toStopId,
    @Nullable String toCoord,
    LocalDate date,
    LocalTime time
  ) throws ExternalRaptorException {
    List<String> command = new ArrayList<>();
    command.add(binaryPath);
    command.add("--data");
    command.add(dataPath);

    if (fromStopId != null) {
      command.add("--from");
      command.add(fromStopId);
    } else if (fromCoord != null) {
      command.add("--from-coord");
      command.add(fromCoord);
    }

    if (toStopId != null) {
      command.add("--to");
      command.add(toStopId);
    } else if (toCoord != null) {
      command.add("--to-coord");
      command.add(toCoord);
    }

    command.add("--date");
    command.add(date.format(DATE_FMT));
    command.add("--time");
    command.add(time.format(TIME_FMT));

    LOG.info("Calling external raptor: {}", String.join(" ", command));
    long startTime = System.currentTimeMillis();

    try {
      ProcessBuilder pb = new ProcessBuilder(command);
      pb.redirectErrorStream(false);
      Process process = pb.start();

      // Read stdout (JSON result)
      byte[] stdoutBytes = process.getInputStream().readAllBytes();
      // Read stderr (diagnostics)
      byte[] stderrBytes = process.getErrorStream().readAllBytes();

      boolean finished = process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS);
      long elapsed = System.currentTimeMillis() - startTime;

      if (!finished) {
        process.destroyForcibly();
        throw new ExternalRaptorException(
          "External raptor timed out after " + timeoutMillis + "ms"
        );
      }

      String stderr = new String(stderrBytes).trim();
      if (!stderr.isEmpty()) {
        LOG.debug("External raptor stderr: {}", stderr);
      }

      int exitCode = process.exitValue();
      if (exitCode != 0) {
        throw new ExternalRaptorException(
          "External raptor exited with code " + exitCode + ": " + stderr
        );
      }

      String stdout = new String(stdoutBytes).trim();
      if (stdout.isEmpty()) {
        LOG.warn("External raptor returned empty output");
        return List.of();
      }

      LOG.info("External raptor completed in {}ms", elapsed);
      return parseResult(stdout);
    } catch (IOException e) {
      throw new ExternalRaptorException(
        "Failed to execute external raptor: " + e.getMessage(),
        e
      );
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ExternalRaptorException("External raptor interrupted", e);
    }
  }

  private List<ExternalJourney> parseResult(String json) {
    try {
      JsonNode root = MAPPER.readTree(json);
      JsonNode journeysNode = root.get("journeys");
      if (journeysNode == null || !journeysNode.isArray()) {
        return List.of();
      }

      List<ExternalJourney> journeys = new ArrayList<>();
      for (JsonNode jNode : journeysNode) {
        List<ExternalLeg> legs = new ArrayList<>();
        JsonNode legsNode = jNode.get("legs");
        if (legsNode != null && legsNode.isArray()) {
          for (JsonNode legNode : legsNode) {
            legs.add(
              new ExternalLeg(
                legNode.path("type").asText("walk"),
                legNode.has("line_id") ? legNode.get("line_id").asText() : null,
                legNode.path("from_stop_id").asText(),
                legNode.path("from_stop_name").asText(),
                legNode.path("to_stop_id").asText(),
                legNode.path("to_stop_name").asText(),
                legNode.has("departure") ? legNode.get("departure").asText() : null,
                legNode.has("arrival") ? legNode.get("arrival").asText() : null,
                legNode.path("duration_seconds").asInt(0)
              )
            );
          }
        }

        journeys.add(
          new ExternalJourney(
            jNode.path("departure").asText(),
            jNode.path("arrival").asText(),
            jNode.path("transfers").asInt(0),
            legs
          )
        );
      }
      return journeys;
    } catch (Exception e) {
      throw new ExternalRaptorException("Failed to parse external raptor JSON output", e);
    }
  }
}
