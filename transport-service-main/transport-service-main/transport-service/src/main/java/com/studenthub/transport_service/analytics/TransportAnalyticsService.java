package com.studenthub.transport_service.analytics;

import com.studenthub.transport_service.analytics.TransportAnalyticsResponse.*;
import com.studenthub.transport_service.data.model.*;
import com.studenthub.transport_service.data.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Read-only aggregation for the management portal's Transport Analytics. See TransportAnalyticsResponse for definitions. */
@Service
public class TransportAnalyticsService {

    static final int ON_TIME_GRACE_MIN = 10;
    static final int OFFLINE_AFTER_MIN = 30;

    private final TransportRouteRepository routeRepository;
    private final VehicleRepository vehicleRepository;
    private final StudentTransportAssignmentRepository assignmentRepository;
    private final TripSessionRepository tripRepository;
    private final StudentTripStatusRepository tripStatusRepository;
    private final VehicleExpenseRepository expenseRepository;
    private final IncidentRepository incidentRepository;
    private final VehicleTrackingRepository trackingRepository;

    public TransportAnalyticsService(TransportRouteRepository routeRepository, VehicleRepository vehicleRepository,
                                     StudentTransportAssignmentRepository assignmentRepository,
                                     TripSessionRepository tripRepository, StudentTripStatusRepository tripStatusRepository,
                                     VehicleExpenseRepository expenseRepository, IncidentRepository incidentRepository,
                                     VehicleTrackingRepository trackingRepository) {
        this.routeRepository = routeRepository;
        this.vehicleRepository = vehicleRepository;
        this.assignmentRepository = assignmentRepository;
        this.tripRepository = tripRepository;
        this.tripStatusRepository = tripStatusRepository;
        this.expenseRepository = expenseRepository;
        this.incidentRepository = incidentRepository;
        this.trackingRepository = trackingRepository;
    }

    static String academicYearOf(LocalDate d) {
        int start = d.getMonthValue() >= 4 ? d.getYear() : d.getYear() - 1;
        return start + "-" + String.format("%02d", (start + 1) % 100);
    }

    @Transactional(readOnly = true)
    public TransportAnalyticsResponse analyse(String requestedYear, LocalDateTime now) {
        LocalDate asOf = now.toLocalDate();
        String year = requestedYear != null && !requestedYear.isBlank() ? requestedYear : academicYearOf(asOf);
        int startYear = Integer.parseInt(year.substring(0, 4));
        LocalDate from = LocalDate.of(startYear, 4, 1), to = LocalDate.of(startYear + 1, 3, 31);
        LocalDate until = asOf.isBefore(to) ? asOf : to;               // nothing after "today" counts
        List<YearMonth> months = new ArrayList<>();
        for (int k = 0; k < 12; k++) months.add(YearMonth.of(startYear, 4).plusMonths(k));
        YearMonth thisMonth = YearMonth.from(asOf);

        List<TransportRoute> routes = routeRepository.findAll();
        List<Vehicle> vehicles = vehicleRepository.findAll();
        List<StudentTransportAssignment> activeAssignments = assignmentRepository.findAll().stream()
                .filter(a -> a.getEffectiveFrom() == null || !a.getEffectiveFrom().isAfter(asOf))
                .filter(a -> a.getEffectiveTo() == null || !a.getEffectiveTo().isBefore(asOf)).toList();
        List<TripSession> trips = tripRepository.findAll().stream()
                .filter(t -> t.getTripDate() != null && !t.getTripDate().isBefore(from) && !t.getTripDate().isAfter(until)).toList();
        Set<Long> tripIds = trips.stream().map(TripSession::getTripId).collect(Collectors.toSet());
        List<StudentTripStatus> statuses = tripStatusRepository.findAll().stream()
                .filter(s -> tripIds.contains(s.getTrip().getTripId())).toList();
        List<VehicleExpense> expenses = expenseRepository.findAll().stream()
                .filter(e -> !e.getExpenseDate().isBefore(from) && !e.getExpenseDate().isAfter(until)).toList();
        List<Incident> incidents = incidentRepository.findAll().stream()
                .filter(i -> !i.getOccurredAt().toLocalDate().isBefore(from) && !i.getOccurredAt().toLocalDate().isAfter(until)).toList();

        Map<Long, Double> opexByVehicle = expenses.stream()
                .collect(Collectors.groupingBy(e -> e.getVehicle().getVehicleId(), Collectors.summingDouble(VehicleExpense::getAmount)));

        // ── routes ──
        List<RouteRow> routeRows = new ArrayList<>();
        long onTimeAll = 0, completedWithEstimateAll = 0, missedAll = 0, pickupsAll = 0;
        for (TransportRoute r : routes) {
            Vehicle v = r.getVehicle();
            long riders = activeAssignments.stream().filter(a -> a.getRoute().getRouteId().equals(r.getRouteId())).count();
            Integer cap = v == null ? null : v.getCapacity();
            Double occ = cap == null || cap == 0 ? null : r1(riders * 100.0 / cap);
            List<TripSession> done = trips.stream().filter(t -> t.getRoute().getRouteId().equals(r.getRouteId())
                    && t.getStatus() == TripStatus.COMPLETED && t.getStartTime() != null && t.getEndTime() != null).toList();
            Integer est = r.getEstimatedTimeMinutes();
            long onTime = est == null ? 0 : done.stream().filter(t -> minutes(t) <= est + ON_TIME_GRACE_MIN).count();
            Double onTimePct = est == null || done.isEmpty() ? null : r1(onTime * 100.0 / done.size());
            Double avgDur = done.isEmpty() ? null : r1(done.stream().mapToLong(TransportAnalyticsService::minutes).average().orElse(0));
            Set<Long> routeTripIds = trips.stream().filter(t -> t.getRoute().getRouteId().equals(r.getRouteId()))
                    .map(TripSession::getTripId).collect(Collectors.toSet());
            List<StudentTripStatus> routeStatuses = statuses.stream().filter(s -> routeTripIds.contains(s.getTrip().getTripId())).toList();
            long missed = routeStatuses.stream().filter(s -> s.getPickupStatus() == PickupStatus.MISSED).count();
            long pickups = routeStatuses.stream().filter(s -> s.getPickupStatus() != PickupStatus.PENDING).count();
            long routeIncidents = incidents.stream().filter(i -> i.getRoute() != null && i.getRoute().getRouteId().equals(r.getRouteId())).count();
            List<String> reasons = new ArrayList<>();
            if (occ != null && occ < 50) reasons.add("Occupancy " + occ + "% (below 50%)");
            if (onTimePct != null && done.size() >= 5 && onTimePct < 80) reasons.add("On time " + onTimePct + "% (below 80%)");
            if (est != null) { onTimeAll += onTime; completedWithEstimateAll += done.size(); }
            missedAll += missed; pickupsAll += pickups;
            routeRows.add(new RouteRow(r.getRouteId(), r.getRouteName(), v == null ? null : v.getRegistrationNumber(),
                    v == null ? null : String.valueOf(v.getVehicleType()), cap, riders, occ, done.size(), onTime, onTimePct,
                    avgDur, est, missed, r2(v == null ? 0 : opexByVehicle.getOrDefault(v.getVehicleId(), 0.0)),
                    routeIncidents, !reasons.isEmpty(), reasons));
        }
        routeRows.sort(Comparator.comparing(RouteRow::routeName, Comparator.nullsLast(String::compareToIgnoreCase)));

        // ── costs ──
        Map<YearMonth, List<VehicleExpense>> byMonth = expenses.stream().collect(Collectors.groupingBy(e -> YearMonth.from(e.getExpenseDate())));
        List<MonthCost> monthly = new ArrayList<>();
        Double prev = null;
        for (YearMonth m : months) {
            List<VehicleExpense> list = byMonth.getOrDefault(m, List.of());
            double total = list.stream().mapToDouble(VehicleExpense::getAmount).sum();
            double fuel = list.stream().filter(e -> e.getCategory() == ExpenseCategory.FUEL).mapToDouble(VehicleExpense::getAmount).sum();
            boolean past = !m.isAfter(thisMonth);
            // only complete months are compared; the current month is still running (month-to-date)
            boolean complete = m.isBefore(thisMonth);
            Double change = !complete || prev == null || prev == 0 ? null : r1((total - prev) / prev * 100);
            monthly.add(new MonthCost(m.toString(), label(m), r2(total), r2(fuel), r2(total - fuel), change, past));
            if (past) prev = total;
        }
        List<VehicleCost> costByVehicle = vehicles.stream()
                .filter(v -> expenses.stream().anyMatch(e -> e.getVehicle().getVehicleId().equals(v.getVehicleId())))
                .map(v -> {
                    List<VehicleExpense> mine = expenses.stream().filter(e -> e.getVehicle().getVehicleId().equals(v.getVehicleId())).toList();
                    List<Double> perMonth = months.stream().map(m -> r2(mine.stream()
                            .filter(e -> YearMonth.from(e.getExpenseDate()).equals(m)).mapToDouble(VehicleExpense::getAmount).sum())).toList();
                    return new VehicleCost(v.getVehicleId(), v.getRegistrationNumber(),
                            r2(mine.stream().mapToDouble(VehicleExpense::getAmount).sum()),
                            r2(mine.stream().filter(e -> e.getCategory() == ExpenseCategory.FUEL).mapToDouble(VehicleExpense::getAmount).sum()),
                            r2(mine.stream().filter(e -> e.getLitres() != null).mapToDouble(VehicleExpense::getLitres).sum()), perMonth);
                })
                .sorted(Comparator.comparingDouble(VehicleCost::total).reversed()).toList();
        List<CategoryCost> byCategory = expenses.stream().collect(Collectors.groupingBy(e -> String.valueOf(e.getCategory())))
                .entrySet().stream().map(e -> new CategoryCost(e.getKey(), r2(e.getValue().stream().mapToDouble(VehicleExpense::getAmount).sum()), e.getValue().size()))
                .sorted(Comparator.comparingDouble(CategoryCost::amount).reversed()).toList();
        double totalOpex = expenses.stream().mapToDouble(VehicleExpense::getAmount).sum();
        double fuelCost = expenses.stream().filter(e -> e.getCategory() == ExpenseCategory.FUEL).mapToDouble(VehicleExpense::getAmount).sum();
        long fuelledVehicles = expenses.stream().filter(e -> e.getCategory() == ExpenseCategory.FUEL).map(e -> e.getVehicle().getVehicleId()).distinct().count();
        // month-on-month: the last complete month vs the one before it
        MonthCost lastFull = monthly.stream().filter(m -> YearMonth.parse(m.month()).isBefore(thisMonth)).reduce((a, b) -> b).orElse(null);
        RouteRow topRoute = routeRows.stream().max(Comparator.comparingDouble(RouteRow::opex)).filter(r -> r.opex() > 0).orElse(null);
        long riders = activeAssignments.size();
        long seats = routes.stream().map(TransportRoute::getVehicle).filter(Objects::nonNull).distinct()
                .mapToLong(v -> v.getCapacity() == null ? 0 : v.getCapacity()).sum();

        // ── incidents ──
        long last30 = incidentRepository.findAll().stream()
                .filter(i -> !i.getOccurredAt().isBefore(now.minusDays(30)) && !i.getOccurredAt().isAfter(now)).count();
        List<IncidentRow> incidentRows = incidents.stream().sorted(Comparator.comparing(Incident::getOccurredAt).reversed())
                .map(i -> new IncidentRow(i.getIncidentId(), i.getOccurredAt(), String.valueOf(i.getType()), String.valueOf(i.getSeverity()),
                        String.valueOf(i.getStatus()), i.getVehicle() == null ? null : i.getVehicle().getRegistrationNumber(),
                        i.getRoute() == null ? null : i.getRoute().getRouteName(), i.getDescription(), i.getResolvedAt(),
                        i.getResolvedAt() == null ? null : r1(ChronoUnit.MINUTES.between(i.getOccurredAt(), i.getResolvedAt()) / 60.0)))
                .toList();
        Double avgResolve = incidentRows.stream().filter(r -> r.hoursToResolve() != null).mapToDouble(IncidentRow::hoursToResolve).average().stream().boxed().findFirst().map(TransportAnalyticsService::r1).orElse(null);
        List<NamedCount> byRoute = countBy(incidents, i -> i.getRoute() == null ? "No route" : i.getRoute().getRouteName());
        List<NamedCount> byType = countBy(incidents, i -> String.valueOf(i.getType()));
        Incidents incidentBlock = new Incidents(last30,
                incidents.stream().filter(i -> i.getSeverity() == IncidentSeverity.HIGH).count(),
                incidents.stream().filter(i -> i.getSeverity() == IncidentSeverity.MEDIUM).count(),
                incidents.stream().filter(i -> i.getSeverity() == IncidentSeverity.LOW).count(),
                incidents.stream().filter(i -> i.getStatus() == IncidentStatus.OPEN).count(),
                incidents.stream().filter(i -> i.getStatus() == IncidentStatus.RESOLVED).count(),
                avgResolve, byRoute, byType, incidentRows);

        // ── live fleet (latest ping per vehicle) ──
        Map<Long, VehicleTracking> latest = trackingRepository.findAll().stream()
                .filter(t -> t.getTimestamp() != null && !t.getTimestamp().isAfter(now))
                .collect(Collectors.toMap(t -> t.getVehicle().getVehicleId(), t -> t,
                        (a, b) -> a.getTimestamp().isAfter(b.getTimestamp()) ? a : b));
        Map<Long, String> routeOfVehicle = new HashMap<>();
        routes.forEach(r -> { if (r.getVehicle() != null) routeOfVehicle.merge(r.getVehicle().getVehicleId(), r.getRouteName(), (a, b) -> a + ", " + b); });
        List<VehicleState> states = vehicles.stream().filter(v -> v.getStatus() == VehicleStatus.ACTIVE).map(v -> {
            VehicleTracking t = latest.get(v.getVehicleId());
            Long ago = t == null ? null : ChronoUnit.MINUTES.between(t.getTimestamp(), now);
            String state = t == null ? "NO_DATA" : ago > OFFLINE_AFTER_MIN ? "OFFLINE" : t.getStatus() == TrackingStatus.DELAYED ? "DELAYED" : "ONLINE";
            return new VehicleState(v.getVehicleId(), v.getRegistrationNumber(), String.valueOf(v.getVehicleType()),
                    routeOfVehicle.get(v.getVehicleId()), v.getDriver() == null ? null : v.getDriver().getFullName(), state,
                    t == null ? null : String.valueOf(t.getStatus()), t == null ? null : t.getTimestamp(), ago,
                    t == null ? null : t.getLatitude(), t == null ? null : t.getLongitude());
        }).sorted(Comparator.comparing(VehicleState::registrationNumber)).toList();
        long onBoard = tripStatusRepository.findAll().stream()
                .filter(s -> asOf.equals(s.getTrip().getTripDate()) && s.getTrip().getStatus() == TripStatus.IN_PROGRESS
                        && s.getPickupStatus() == PickupStatus.PICKED_UP && s.getDropoffStatus() == DropoffStatus.PENDING).count();
        Fleet fleet = new Fleet(states.size(), states.stream().filter(s -> s.state().equals("ONLINE")).count(),
                states.stream().filter(s -> s.state().equals("DELAYED")).count(),
                states.stream().filter(s -> s.state().equals("OFFLINE")).count(),
                states.stream().filter(s -> s.state().equals("NO_DATA")).count(), onBoard, states);

        Summary summary = new Summary(routes.stream().filter(r -> r.getVehicle() != null).count(), riders, seats,
                seats == 0 ? null : r1(riders * 100.0 / seats),
                completedWithEstimateAll == 0 ? null : r1(onTimeAll * 100.0 / completedWithEstimateAll),
                completedWithEstimateAll, routeRows.stream().filter(RouteRow::underperforming).count(),
                r2(totalOpex), r2(fuelCost), fuelledVehicles == 0 ? null : r2(fuelCost / fuelledVehicles),
                lastFull == null ? null : lastFull.changePct(), lastFull == null ? null : lastFull.label(),
                topRoute == null ? null : topRoute.routeName(), topRoute == null ? 0 : topRoute.opex(),
                riders == 0 ? null : r2(totalOpex / riders), missedAll, pickupsAll);

        return new TransportAnalyticsResponse(year, asOf, summary, routeRows, monthly, costByVehicle, byCategory, incidentBlock, fleet);
    }

    private static long minutes(TripSession t) {
        return ChronoUnit.MINUTES.between(t.getStartTime(), t.getEndTime());
    }

    private static <T> List<NamedCount> countBy(List<T> list, java.util.function.Function<T, String> key) {
        return list.stream().collect(Collectors.groupingBy(key, Collectors.counting())).entrySet().stream()
                .map(e -> new NamedCount(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingLong(NamedCount::count).reversed()).toList();
    }

    private static String label(YearMonth m) {
        return m.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + String.valueOf(m.getYear()).substring(2);
    }

    private static double r1(double d) { return Math.round(d * 10) / 10.0; }

    private static double r2(double d) { return Math.round(d * 100) / 100.0; }
}
