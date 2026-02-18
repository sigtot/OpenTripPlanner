package org.opentripplanner.routing.algorithm.raptoradapter.router;

import static org.opentripplanner.routing.algorithm.raptoradapter.router.street.AccessEgressType.ACCESS;
import static org.opentripplanner.routing.algorithm.raptoradapter.router.street.AccessEgressType.EGRESS;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.ridehailing.RideHailingAccessShifter;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.graph_builder.module.nearbystops.TransitServiceResolver;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.raptor.RaptorService;
import org.opentripplanner.raptor.api.path.RaptorPath;
import org.opentripplanner.raptor.api.response.RaptorResponse;
import org.opentripplanner.raptor.spi.ExtraMcRouterSearch;
import org.opentripplanner.routing.algorithm.mapping.RaptorPathToItineraryMapper;
import org.opentripplanner.routing.algorithm.raptoradapter.router.externalraptor.ExternalRaptorConfig;
import org.opentripplanner.routing.algorithm.raptoradapter.router.externalraptor.ExternalRaptorException;
import org.opentripplanner.routing.algorithm.raptoradapter.router.externalraptor.ExternalRaptorResponseMapper;
import org.opentripplanner.routing.algorithm.raptoradapter.router.externalraptor.ExternalRaptorRouter;
import org.opentripplanner.routing.algorithm.raptoradapter.router.street.AccessEgressPenaltyDecorator;
import org.opentripplanner.routing.algorithm.raptoradapter.router.street.AccessEgressRouter;
import org.opentripplanner.routing.algorithm.raptoradapter.router.street.AccessEgressType;
import org.opentripplanner.routing.algorithm.raptoradapter.router.street.AccessEgresses;
import org.opentripplanner.routing.algorithm.raptoradapter.router.street.FlexAccessEgressRouter;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RaptorTransitData;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RoutingAccessEgress;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripSchedule;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.mappers.AccessEgressMapper;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.mappers.DirectTransitRequestMapper;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.mappers.RaptorRequestMapper;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.request.DefaultTransitDataProviderFilter;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.request.RaptorRoutingRequestTransitData;
import org.opentripplanner.routing.algorithm.transferoptimization.configure.TransferOptimizationServiceConfigurator;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.StreetMode;
import org.opentripplanner.routing.api.request.request.StreetRequest;
import org.opentripplanner.routing.api.response.InputField;
import org.opentripplanner.routing.api.response.RoutingError;
import org.opentripplanner.routing.api.response.RoutingErrorCode;
import org.opentripplanner.routing.error.RoutingValidationException;
import org.opentripplanner.routing.framework.DebugTimingAggregator;
import org.opentripplanner.routing.linking.LinkingContext;
import org.opentripplanner.routing.via.ViaCoordinateTransferFactory;
import org.opentripplanner.standalone.api.OtpServerRequestContext;
import org.opentripplanner.transit.model.framework.EntityNotFoundException;
import org.opentripplanner.transit.model.network.grouppriority.TransitGroupPriorityService;
import org.opentripplanner.transit.model.site.StopLocation;

public class TransitRouter {

  private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(
    TransitRouter.class
  );

  public static final int NOT_SET = -1;

  private final RouteRequest request;
  private final OtpServerRequestContext serverContext;
  private final TransitGroupPriorityService transitGroupPriorityService;
  private final DebugTimingAggregator debugTimingAggregator;
  private final ZonedDateTime transitSearchTimeZero;
  private final AdditionalSearchDays additionalSearchDays;
  private final ViaCoordinateTransferFactory viaTransferResolver;
  private final LinkingContext linkingContext;
  private final AccessEgressRouter accessEgressRouter;

  @Nullable
  private final ExternalRaptorRouter externalRaptorRouter;

  @Nullable
  private final ExternalRaptorConfig externalRaptorConfig;

  private TransitRouter(
    RouteRequest request,
    OtpServerRequestContext serverContext,
    TransitGroupPriorityService transitGroupPriorityService,
    ZonedDateTime transitSearchTimeZero,
    AdditionalSearchDays additionalSearchDays,
    DebugTimingAggregator debugTimingAggregator,
    LinkingContext linkingContext,
    @Nullable ExternalRaptorRouter externalRaptorRouter,
    @Nullable ExternalRaptorConfig externalRaptorConfig
  ) {
    this.request = request;
    this.serverContext = serverContext;
    this.transitGroupPriorityService = transitGroupPriorityService;
    this.transitSearchTimeZero = transitSearchTimeZero;
    this.additionalSearchDays = additionalSearchDays;
    this.debugTimingAggregator = debugTimingAggregator;
    this.viaTransferResolver = serverContext.viaTransferResolver();
    this.linkingContext = linkingContext;
    this.accessEgressRouter = new AccessEgressRouter(
      new TransitServiceResolver(serverContext.transitService())
    );
    this.externalRaptorRouter = externalRaptorRouter;
    this.externalRaptorConfig = externalRaptorConfig;
  }

  public static TransitRouterResult route(
    RouteRequest request,
    OtpServerRequestContext serverContext,
    TransitGroupPriorityService priorityGroupConfigurator,
    ZonedDateTime transitSearchTimeZero,
    AdditionalSearchDays additionalSearchDays,
    DebugTimingAggregator debugTimingAggregator,
    LinkingContext linkingContext
  ) {
    return route(
      request,
      serverContext,
      priorityGroupConfigurator,
      transitSearchTimeZero,
      additionalSearchDays,
      debugTimingAggregator,
      linkingContext,
      null,
      null
    );
  }

  public static TransitRouterResult route(
    RouteRequest request,
    OtpServerRequestContext serverContext,
    TransitGroupPriorityService priorityGroupConfigurator,
    ZonedDateTime transitSearchTimeZero,
    AdditionalSearchDays additionalSearchDays,
    DebugTimingAggregator debugTimingAggregator,
    LinkingContext linkingContext,
    @Nullable ExternalRaptorRouter externalRaptorRouter,
    @Nullable ExternalRaptorConfig externalRaptorConfig
  ) {
    TransitRouter transitRouter = new TransitRouter(
      request,
      serverContext,
      priorityGroupConfigurator,
      transitSearchTimeZero,
      additionalSearchDays,
      debugTimingAggregator,
      linkingContext,
      externalRaptorRouter,
      externalRaptorConfig
    );

    return transitRouter.route();
  }

  private TransitRouterResult route() {
    if (!request.journey().transit().enabled()) {
      return new TransitRouterResult(List.of(), null);
    }

    if (!serverContext.transitService().transitFeedCovers(request.dateTime())) {
      throw new RoutingValidationException(
        List.of(new RoutingError(RoutingErrorCode.OUTSIDE_SERVICE_PERIOD, InputField.DATE_TIME))
      );
    }

    // Try external raptor first if configured and applicable
    if (shouldUseExternalRaptor()) {
      var externalResult = tryExternalRaptorRoute();
      if (externalResult != null) {
        return externalResult;
      }
      // Fall through to built-in raptor if external failed
    }

    var raptorTransitData = request.preferences().transit().ignoreRealtimeUpdates()
      ? serverContext.transitService().getRaptorTransitData()
      : serverContext.transitService().getRealtimeRaptorTransitData();

    var requestTransitDataProvider = createRequestTransitDataProvider(raptorTransitData);

    debugTimingAggregator.finishedPatternFiltering();

    var accessEgresses = fetchAccessEgresses();

    debugTimingAggregator.finishedAccessEgress(
      accessEgresses.getAccesses().size(),
      accessEgresses.getEgresses().size()
    );

    // Prepare transit search

    var mapper = RaptorRequestMapper.<TripSchedule>of(
      request,
      transitSearchTimeZero,
      serverContext.raptorConfig().isMultiThreaded(),
      accessEgresses.getAccesses(),
      accessEgresses.getEgresses(),
      serverContext.meterRegistry(),
      viaTransferResolver,
      this::listStopIndexes,
      linkingContext
    );
    var raptorRequest = mapper.mapRaptorRequest();

    // Transit routing using Raptor
    var raptorService = new RaptorService<>(
      serverContext.raptorConfig(),
      createExtraMcRouterSearch(accessEgresses, raptorTransitData)
    );
    var transitResponse = raptorService.route(raptorRequest, requestTransitDataProvider);

    checkIfTransitConnectionExists(transitResponse);

    Collection<RaptorPath<TripSchedule>> paths = transitResponse.paths();

    debugTimingAggregator.finishedRaptorSearch();

    // Route Direct transit
    var directRequest = DirectTransitRequestMapper.map(
      request,
      transitResponse.requestUsed().searchParams()
    );
    if (directRequest.isPresent()) {
      debugTimingAggregator.startedDirectTransitSearch();
      var directPaths = raptorService.findAllDirectTransit(
        directRequest.get(),
        requestTransitDataProvider
      );
      paths = new ArrayList<>(paths);
      paths.addAll(directPaths);
      debugTimingAggregator.finishedDirectTransitSearch();
    }
    debugTimingAggregator.startedItineraryCreation();

    // TODO VIA - Temporarily turn OptimizeTransfers OFF for VIA search until the service support via
    //            Remove '&& !request.isViaSearch()'
    if (
      OTPFeature.OptimizeTransfers.isOn() &&
      !transitResponse.containsUnknownPaths() &&
      // TODO VIA - This is temporary, we want pass via info in paths so transfer optimizer can
      //            skip legs containing via points.
      request.allowTransferOptimization()
    ) {
      var service = TransferOptimizationServiceConfigurator.createOptimizeTransferService(
        raptorTransitData::getStopByIndex,
        requestTransitDataProvider.stopNameResolver(),
        serverContext.transitService().getConstrainedTransferService(),
        requestTransitDataProvider,
        raptorTransitData.getStopBoardAlightTransferCosts(),
        request.preferences().transfer().optimization(),
        raptorRequest.searchParams().viaLocations()
      );
      paths = service.optimize(paths);
    }

    // Create itineraries

    RaptorPathToItineraryMapper<TripSchedule> itineraryMapper = new RaptorPathToItineraryMapper<>(
      serverContext.graph(),
      serverContext.transitService(),
      serverContext.streetDetailsService(),
      raptorTransitData,
      transitSearchTimeZero,
      request
    );

    List<Itinerary> itineraries = paths.stream().map(itineraryMapper::createItinerary).toList();

    debugTimingAggregator.finishedItineraryCreation();

    return new TransitRouterResult(itineraries, transitResponse.requestUsed().searchParams());
  }

  /**
   * Check if external raptor should be used for this request. External raptor is used when
   * configured and the request has valid from/to locations (either stop IDs or coordinates).
   */
  private boolean shouldUseExternalRaptor() {
    if (externalRaptorRouter == null || externalRaptorConfig == null) {
      return false;
    }
    return request.from().isSpecified() && request.to().isSpecified();
  }

  /**
   * Attempt to route using the external raptor engine. Returns null if the external engine
   * fails or cannot handle this request, allowing fallback to the built-in raptor.
   */
  @Nullable
  private TransitRouterResult tryExternalRaptorRoute() {
    try {
      var fromStopId = request.from().stopId;
      var toStopId = request.to().stopId;

      // Resolve coordinates for the external engine.
      // If request has stop IDs, resolve them to coordinates via transit service.
      // If request has only lat/lon, use those directly.
      String fromCoord = fromStopId != null
        ? resolveStopCoordinate(fromStopId)
        : request.from().lat + "," + request.from().lng;
      String toCoord = toStopId != null
        ? resolveStopCoordinate(toStopId)
        : request.to().lat + "," + request.to().lng;

      ZonedDateTime dateTime = transitSearchTimeZero;
      LocalDate date = dateTime.toLocalDate();
      LocalTime time = request.dateTime().atZone(dateTime.getZone()).toLocalTime();

      LOG.info(
        "Routing via external raptor: {} -> {} at {} {}",
        fromCoord,
        toCoord,
        date,
        time
      );

      var journeys = externalRaptorRouter.route(
        null,
        fromCoord,
        null,
        toCoord,
        date,
        time
      );

      if (journeys.isEmpty()) {
        LOG.info("External raptor returned no results, falling back to built-in raptor");
        return null;
      }

      var responseMapper = new ExternalRaptorResponseMapper(
        serverContext.transitService(),
        externalRaptorConfig.feedId(),
        serverContext.transitService().getTimeZone()
      );

      List<Itinerary> itineraries = responseMapper.mapJourneys(journeys, date);

      LOG.info(
        "External raptor returned {} journeys, mapped to {} itineraries",
        journeys.size(),
        itineraries.size()
      );

      debugTimingAggregator.finishedRaptorSearch();
      debugTimingAggregator.finishedItineraryCreation();

      return new TransitRouterResult(itineraries, null);
    } catch (ExternalRaptorException e) {
      LOG.warn("External raptor failed, falling back to built-in raptor: {}", e.getMessage());
      return null;
    }
  }

  /**
   * Resolve a FeedScopedId to a "lat,lon" coordinate string for the external raptor engine.
   * Tries the stop location first, then falls back to any group (Station/MultiModalStation).
   */
  private String resolveStopCoordinate(FeedScopedId stopId) {
    var transitService = serverContext.transitService();
    var stop = transitService.getStopLocation(stopId);
    if (stop != null) {
      return stop.getLat() + "," + stop.getLon();
    }
    var group = transitService.getStopLocationsGroup(stopId);
    if (group != null) {
      var coord = group.getCoordinate();
      return coord.latitude() + "," + coord.longitude();
    }
    return null;
  }

  private AccessEgresses fetchAccessEgresses() {
    final var accessList = new ArrayList<RoutingAccessEgress>();
    final var egressList = new ArrayList<RoutingAccessEgress>();

    if (OTPFeature.ParallelRouting.isOn()) {
      try {
        // TODO: This is not using {@link OtpRequestThreadFactory} which mean we do not get
        //       log-trace-parameters-propagation and graceful timeout handling here.
        CompletableFuture.allOf(
          CompletableFuture.runAsync(() -> accessList.addAll(fetchAccess())),
          CompletableFuture.runAsync(() -> egressList.addAll(fetchEgress()))
        ).join();
      } catch (CompletionException e) {
        RoutingValidationException.unwrapAndRethrowCompletionException(e);
      }
    } else {
      accessList.addAll(fetchAccess());
      egressList.addAll(fetchEgress());
    }

    verifyAccessEgress(accessList, egressList);

    // Decorate access/egress with a penalty to make it less favourable than transit
    var penaltyDecorator = new AccessEgressPenaltyDecorator(
      request.journey().access().mode(),
      request.journey().egress().mode(),
      request.preferences().street().accessEgress().penalty()
    );

    var accessListWithPenalty = penaltyDecorator.decorateAccess(accessList);
    var egressListWithPenalty = penaltyDecorator.decorateEgress(egressList);

    return new AccessEgresses(accessListWithPenalty, egressListWithPenalty);
  }

  private Collection<? extends RoutingAccessEgress> fetchAccess() {
    debugTimingAggregator.startedAccessCalculating();
    var list = fetchAccessEgresses(ACCESS);
    debugTimingAggregator.finishedAccessCalculating();
    return list;
  }

  private Collection<? extends RoutingAccessEgress> fetchEgress() {
    debugTimingAggregator.startedEgressCalculating();
    var list = fetchAccessEgresses(EGRESS);
    debugTimingAggregator.finishedEgressCalculating();
    return list;
  }

  private Collection<? extends RoutingAccessEgress> fetchAccessEgresses(AccessEgressType type) {
    var streetRequest = type.isAccess() ? request.journey().access() : request.journey().egress();
    StreetMode mode = streetRequest.mode();

    // Prepare access/egress lists
    var accessBuilder = request.copyOf();

    if (type.isAccess()) {
      accessBuilder.withPreferences(p -> {
        p.withBike(b -> b.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(false)));
        p.withCar(c -> c.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(false)));
        p.withScooter(s ->
          s.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(false))
        );
      });
    }

    var accessRequest = accessBuilder.buildRequest();
    var accessEgressPreferences = accessRequest.preferences().street().accessEgress();

    Duration durationLimit = accessEgressPreferences.maxDuration().valueOf(mode);
    int stopCountLimit = accessEgressPreferences.maxStopCountLimit().limitForMode(mode);

    var nearbyStops = accessEgressRouter.findAccessEgresses(
      accessRequest,
      streetRequest,
      serverContext.listExtensionRequestContexts(accessRequest),
      type,
      durationLimit,
      stopCountLimit,
      linkingContext
    );
    var accessEgresses = AccessEgressMapper.mapNearbyStops(nearbyStops, type);
    accessEgresses = timeshiftRideHailing(streetRequest, type, accessEgresses);

    var results = new ArrayList<>(accessEgresses);

    // Special handling of flex accesses
    if (OTPFeature.FlexRouting.isOn() && mode == StreetMode.FLEXIBLE) {
      var flexAccessList = FlexAccessEgressRouter.routeAccessEgress(
        accessRequest,
        accessEgressRouter,
        serverContext,
        additionalSearchDays,
        serverContext.flexParameters(),
        serverContext.listExtensionRequestContexts(accessRequest),
        type,
        linkingContext
      );

      results.addAll(AccessEgressMapper.mapFlexAccessEgresses(flexAccessList, type));
    }

    return results;
  }

  /**
   * Given a list of {@code results} shift the access ones that contain driving so that they only
   * start at the time when the ride hailing vehicle can actually be there to pick up passengers.
   * <p>
   * If there are accesses/egresses with only walking, then they remain unchanged.
   * <p>
   * This method is a good candidate to be moved to the access/egress filter chain when that has
   * been added.
   */
  private List<RoutingAccessEgress> timeshiftRideHailing(
    StreetRequest streetRequest,
    AccessEgressType type,
    List<RoutingAccessEgress> accessEgressList
  ) {
    if (streetRequest.mode() != StreetMode.CAR_HAILING) {
      return accessEgressList;
    }
    return RideHailingAccessShifter.shiftAccesses(
      type.isAccess(),
      accessEgressList,
      serverContext.rideHailingServices(),
      request,
      Instant.now()
    );
  }

  private RaptorRoutingRequestTransitData createRequestTransitDataProvider(
    RaptorTransitData raptorTransitData
  ) {
    return new RaptorRoutingRequestTransitData(
      raptorTransitData,
      transitGroupPriorityService,
      transitSearchTimeZero,
      additionalSearchDays.additionalSearchDaysInPast(),
      additionalSearchDays.additionalSearchDaysInFuture(),
      DefaultTransitDataProviderFilter.ofRequest(request),
      request
    );
  }

  private void verifyAccessEgress(Collection<?> access, Collection<?> egress) {
    boolean accessExist = !access.isEmpty();
    boolean egressExist = !egress.isEmpty();

    if (accessExist && egressExist) {
      return;
    }

    List<RoutingError> routingErrors = new ArrayList<>();
    if (!accessExist) {
      routingErrors.add(
        new RoutingError(RoutingErrorCode.NO_STOPS_IN_RANGE, InputField.FROM_PLACE)
      );
    }
    if (!egressExist) {
      routingErrors.add(new RoutingError(RoutingErrorCode.NO_STOPS_IN_RANGE, InputField.TO_PLACE));
    }

    throw new RoutingValidationException(routingErrors);
  }

  /**
   * If no paths or search window is found, we assume there is no transit connection between the
   * origin and destination.
   */
  private void checkIfTransitConnectionExists(RaptorResponse<TripSchedule> response) {
    if (response.noConnectionFound()) {
      throw new RoutingValidationException(
        List.of(new RoutingError(RoutingErrorCode.NO_TRANSIT_CONNECTION, null))
      );
    }
  }

  private IntStream listStopIndexes(FeedScopedId stopLocationId) {
    Collection<StopLocation> stops = serverContext
      .transitService()
      .findStopOrChildStops(stopLocationId);

    if (stops.isEmpty()) {
      throw new EntityNotFoundException(
        "Stop, station, multimodal station or group of stations",
        stopLocationId
      );
    }
    return stops.stream().mapToInt(StopLocation::getIndex);
  }

  /**
   * An optional factory for creating a decorator around the multi-criteria RangeRaptor instance.
   */
  @Nullable
  private ExtraMcRouterSearch<TripSchedule> createExtraMcRouterSearch(
    AccessEgresses accessEgresses,
    RaptorTransitData raptorTransitData
  ) {
    if (OTPFeature.Sorlandsbanen.isOff()) {
      return null;
    }
    var service = serverContext.sorlandsbanenService();
    return service == null
      ? null
      : service.createExtraMcRouterSearch(request, accessEgresses, raptorTransitData);
  }
}
