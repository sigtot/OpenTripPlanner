package org.opentripplanner.model.plan.leg;

import static org.opentripplanner.model.plan.Itinerary.UNKNOWN;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.model.fare.FareOffer;
import org.opentripplanner.model.plan.Emission;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.raptor.spi.RaptorCostCalculator;
import org.opentripplanner.routing.alertpatch.TransitAlert;
import org.opentripplanner.utils.time.TimeUtils;

/**
 * A transit leg produced by an external RAPTOR engine. This leg has basic time and place
 * information but lacks the full trip/pattern details that OTP's internal raptor provides.
 * <p>
 * This is a proof-of-concept class. When the external engine is enhanced to provide
 * trip IDs and pattern information, this should be replaced with a proper
 * {@link ScheduledTransitLeg}.
 */
public class ExternalTransitLeg implements Leg {

  private final Place from;
  private final Place to;
  private final ZonedDateTime startTime;
  private final ZonedDateTime endTime;
  @Nullable
  private final String lineId;

  public ExternalTransitLeg(
    Place from,
    Place to,
    ZonedDateTime startTime,
    ZonedDateTime endTime,
    @Nullable String lineId
  ) {
    this.from = from;
    this.to = to;
    this.startTime = TimeUtils.normalize(startTime);
    this.endTime = TimeUtils.normalize(endTime);
    this.lineId = lineId;
  }

  @Override
  public boolean isTransitLeg() {
    return true;
  }

  @Override
  public boolean hasSameMode(Leg other) {
    return other instanceof ExternalTransitLeg;
  }

  @Override
  public Place from() {
    return from;
  }

  @Override
  public Place to() {
    return to;
  }

  @Override
  public ZonedDateTime startTime() {
    return startTime;
  }

  @Override
  public ZonedDateTime endTime() {
    return endTime;
  }

  @Override
  public LegCallTime start() {
    return LegCallTime.ofStatic(startTime);
  }

  @Override
  public LegCallTime end() {
    return LegCallTime.ofStatic(endTime);
  }

  @Override
  public double distanceMeters() {
    return UNKNOWN;
  }

  @Nullable
  @Override
  public LineString legGeometry() {
    return null;
  }

  @Override
  public Set<TransitAlert> listTransitAlerts() {
    return Set.of();
  }

  @Nullable
  @Override
  public Emission emissionPerPerson() {
    return null;
  }

  @Nullable
  @Override
  public Leg withEmissionPerPerson(Emission emissionPerPerson) {
    return null;
  }

  @Override
  public int generalizedCost() {
    return RaptorCostCalculator.ZERO_COST;
  }

  @Override
  public List<FareOffer> fareOffers() {
    return List.of();
  }

  @Nullable
  public String lineId() {
    return lineId;
  }

  @Override
  public String toString() {
    return "ExternalTransitLeg[" + lineId + " " + from + " -> " + to + "]";
  }
}
