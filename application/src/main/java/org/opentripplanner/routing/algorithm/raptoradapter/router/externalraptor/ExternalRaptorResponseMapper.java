package org.opentripplanner.routing.algorithm.raptoradapter.router.externalraptor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.framework.model.Cost;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.model.plan.leg.ExternalTransitLeg;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.service.TransitService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Maps results from the external RAPTOR engine to OTP {@link Itinerary} objects.
 * <p>
 * The external engine returns stop IDs in NSR format (e.g. "NSR:Quay:12345"),
 * which are resolved to OTP {@link StopLocation} objects via the transit service.
 * Transit legs are mapped to {@link ExternalTransitLeg} since the external engine
 * doesn't provide full trip/pattern information.
 */
public class ExternalRaptorResponseMapper {

  private static final Logger LOG = LoggerFactory.getLogger(ExternalRaptorResponseMapper.class);
  private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

  private final TransitService transitService;
  private final String feedId;
  private final ZoneId zoneId;

  public ExternalRaptorResponseMapper(
    TransitService transitService,
    String feedId,
    ZoneId zoneId
  ) {
    this.transitService = transitService;
    this.feedId = feedId;
    this.zoneId = zoneId;
  }

  public List<Itinerary> mapJourneys(List<ExternalJourney> journeys, LocalDate date) {
    List<Itinerary> itineraries = new ArrayList<>();
    for (ExternalJourney journey : journeys) {
      Itinerary itinerary = mapJourney(journey, date);
      if (itinerary != null) {
        itineraries.add(itinerary);
      }
    }
    return itineraries;
  }

  @Nullable
  private Itinerary mapJourney(ExternalJourney journey, LocalDate date) {
    List<Leg> legs = new ArrayList<>();
    for (ExternalLeg externalLeg : journey.legs()) {
      Leg leg = mapLeg(externalLeg, date);
      if (leg != null) {
        legs.add(leg);
      }
    }
    if (legs.isEmpty()) {
      return null;
    }
    return Itinerary.ofScheduledTransit(legs).withGeneralizedCost(Cost.ZERO).build();
  }

  @Nullable
  private Leg mapLeg(ExternalLeg externalLeg, LocalDate date) {
    Place from = resolvePlace(externalLeg.fromStopId(), externalLeg.fromStopName());
    Place to = resolvePlace(externalLeg.toStopId(), externalLeg.toStopName());

    if (externalLeg.isWalk()) {
      return mapWalkLeg(externalLeg, from, to, date);
    } else if (externalLeg.isTransit()) {
      return mapTransitLeg(externalLeg, from, to, date);
    }
    LOG.warn("Unknown leg type: {}", externalLeg.legType());
    return null;
  }

  private Leg mapWalkLeg(ExternalLeg externalLeg, Place from, Place to, LocalDate date) {
    ZonedDateTime startTime = resolveTime(externalLeg.departure(), date);
    ZonedDateTime endTime = resolveTime(externalLeg.arrival(), date);

    // If walk legs don't have explicit times, estimate from duration
    if (startTime == null && endTime == null) {
      // Walk legs without times - we'll leave them as-is with a dummy time
      startTime = date.atStartOfDay(zoneId);
      endTime = startTime.plusSeconds(externalLeg.durationSeconds());
    } else if (startTime != null && endTime == null) {
      endTime = startTime.plusSeconds(externalLeg.durationSeconds());
    } else if (startTime == null) {
      startTime = endTime.minusSeconds(externalLeg.durationSeconds());
    }

    // Approximate walk distance from duration at 1.3 m/s walk speed
    double distanceMeters = externalLeg.durationSeconds() * 1.3;

    return StreetLeg
      .of()
      .withMode(TraverseMode.WALK)
      .withStartTime(startTime)
      .withEndTime(endTime)
      .withFrom(from)
      .withTo(to)
      .withDistanceMeters(distanceMeters)
      .build();
  }

  private Leg mapTransitLeg(ExternalLeg externalLeg, Place from, Place to, LocalDate date) {
    ZonedDateTime startTime = resolveTime(externalLeg.departure(), date);
    ZonedDateTime endTime = resolveTime(externalLeg.arrival(), date);

    if (startTime == null || endTime == null) {
      LOG.warn("Transit leg missing departure/arrival time, skipping");
      return null;
    }

    return new ExternalTransitLeg(from, to, startTime, endTime, externalLeg.lineId(), feedId);
  }

  private Place resolvePlace(String stopId, String stopName) {
    StopLocation stop = resolveStop(stopId);
    if (stop != null) {
      return Place.forStop(stop);
    }
    // Fallback: create a place without a stop reference
    return Place.normal(null, null, new NonLocalizedString(stopName));
  }

  @Nullable
  private StopLocation resolveStop(String stopId) {
    // Try the ID as-is first (works for NSR:Quay:X and NSR:StopPlace:X)
    StopLocation stop = transitService.getStopLocation(new FeedScopedId(feedId, stopId));
    if (stop != null) {
      return stop;
    }

    // The external engine may return provider SSP IDs like "RUT:ScheduledStopPoint:7203".
    // Try extracting the numeric part and looking up as NSR:Quay:X.
    if (stopId.contains("ScheduledStopPoint:")) {
      String numericPart = stopId.substring(stopId.lastIndexOf(':') + 1);
      stop = transitService.getStopLocation(new FeedScopedId(feedId, "NSR:Quay:" + numericPart));
      if (stop != null) {
        return stop;
      }
    }

    LOG.debug("Could not resolve stop {} in OTP transit service", stopId);
    return stop;
  }

  @Nullable
  private ZonedDateTime resolveTime(String timeStr, LocalDate date) {
    if (timeStr == null) {
      return null;
    }
    try {
      LocalTime localTime = LocalTime.parse(timeStr, TIME_FMT);
      return ZonedDateTime.of(date, localTime, zoneId);
    } catch (Exception e) {
      LOG.warn("Failed to parse time: {}", timeStr);
      return null;
    }
  }
}
