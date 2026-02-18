package org.opentripplanner.model.plan.leg;

import static org.opentripplanner.model.plan.Itinerary.UNKNOWN;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.model.fare.FareOffer;
import org.opentripplanner.model.plan.Emission;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.model.plan.TransitLeg;
import org.opentripplanner.raptor.spi.RaptorCostCalculator;
import org.opentripplanner.routing.alertpatch.TransitAlert;
import org.opentripplanner.transit.model.basic.TransitMode;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.organization.Agency;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.utils.time.TimeUtils;

/**
 * A transit leg produced by an external RAPTOR engine. This leg has basic time and place
 * information but lacks the full trip/pattern details that OTP's internal raptor provides.
 * <p>
 * This is a proof-of-concept class. When the external engine is enhanced to provide
 * trip IDs and pattern information, this should be replaced with a proper
 * {@link ScheduledTransitLeg}.
 */
public class ExternalTransitLeg implements TransitLeg {

  private final Place from;
  private final Place to;
  private final ZonedDateTime startTime;
  private final ZonedDateTime endTime;
  @Nullable
  private final String lineId;
  private final Route route;
  private final Trip trip;

  public ExternalTransitLeg(
    Place from,
    Place to,
    ZonedDateTime startTime,
    ZonedDateTime endTime,
    @Nullable String lineId,
    String feedId
  ) {
    this.from = from;
    this.to = to;
    this.startTime = TimeUtils.normalize(startTime);
    this.endTime = TimeUtils.normalize(endTime);
    this.lineId = lineId;

    String routeId = lineId != null ? lineId : "external-unknown";
    Agency agency = Agency
      .of(new FeedScopedId(feedId, "external-agency"))
      .withName("External")
      .withTimezone("Europe/Oslo")
      .build();
    this.route = Route
      .of(new FeedScopedId(feedId, routeId))
      .withAgency(agency)
      .withMode(TransitMode.BUS)
      .withShortName(routeId)
      .build();
    this.trip = Trip
      .of(new FeedScopedId(feedId, "external-trip-" + routeId))
      .withRoute(this.route)
      .build();
  }

  @Override
  public Route route() {
    return route;
  }

  @Override
  public Trip trip() {
    return trip;
  }

  @Override
  public Agency agency() {
    return route.getAgency();
  }

  @Override
  public LocalDate serviceDate() {
    return startTime.toLocalDate();
  }

  @Override
  public TransitMode mode() {
    return TransitMode.BUS;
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
  public Integer boardStopPosInPattern() {
    return 0;
  }

  @Override
  public Integer alightStopPosInPattern() {
    return 1;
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

  @Override
  public ExternalTransitLeg decorateWithAlerts(Set<TransitAlert> alerts) {
    return this;
  }

  @Override
  public ExternalTransitLeg decorateWithFareOffers(List<FareOffer> fares) {
    return this;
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
