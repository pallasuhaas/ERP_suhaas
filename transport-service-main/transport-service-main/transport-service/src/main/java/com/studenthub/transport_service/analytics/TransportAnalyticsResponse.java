package com.studenthub.transport_service.analytics;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Management / Super Admin transport performance for one academic year (April to March).
 *
 * Definitions:
 *  - occupancy      = students with an active assignment on the route / seats on the route's vehicle
 *  - on time        = a COMPLETED trip whose duration (end - start) is within the route's estimated time + 10 min
 *  - underperforming route = occupancy below 50% or on-time rate below 80% (on-time only judged with 5+ trips)
 *  - opex           = vehicle expenses (fuel, maintenance, repairs, tyres, insurance...) in the period;
 *                     a route's opex is its vehicle's opex
 *  - fleet state    = from each vehicle's latest GPS ping: NO_DATA (never pinged), OFFLINE (last ping older
 *                     than 30 min), DELAYED (latest status DELAYED), else ONLINE
 */
public record TransportAnalyticsResponse(
        String academicYear,
        LocalDate asOf,
        Summary summary,
        List<RouteRow> routes,
        List<MonthCost> monthlyCost,
        List<VehicleCost> costByVehicle,
        List<CategoryCost> costByCategory,
        Incidents incidents,
        Fleet fleet
) {
    public record Summary(long activeRoutes, long riders, long seats, Double occupancyPct, Double onTimePct,
                          long completedTrips, long underperformingRoutes, double totalOpex, double fuelCost,
                          Double avgFuelCostPerVehicle, Double momChangePct, String momMonth,
                          String highestCostRoute, double highestCostRouteAmount, Double costPerRider,
                          long missedPickups, long pickupsRecorded) {}

    public record RouteRow(Long routeId, String routeName, String vehicleReg, String vehicleType, Integer capacity,
                           long riders, Double occupancyPct, long completedTrips, long onTimeTrips, Double onTimePct,
                           Double avgDurationMin, Integer estimatedMin, long missedPickups, double opex,
                           long incidents, boolean underperforming, List<String> reasons) {}

    /** total opex per month; changePct vs the previous month (null when there is nothing to compare). */
    public record MonthCost(String month, String label, double total, double fuel, double other, Double changePct,
                            boolean past) {}

    /** one series per vehicle, monthly values aligned with monthlyCost */
    public record VehicleCost(Long vehicleId, String registrationNumber, double total, double fuel, double litres,
                              List<Double> monthly) {}

    public record CategoryCost(String category, double amount, long entries) {}

    public record Incidents(long last30Days, long high, long medium, long low, long open, long resolved,
                            Double avgHoursToResolve, List<NamedCount> byRoute, List<NamedCount> byType,
                            List<IncidentRow> rows) {}

    public record NamedCount(String name, long count) {}

    public record IncidentRow(Long incidentId, LocalDateTime occurredAt, String type, String severity, String status,
                              String vehicleReg, String routeName, String description, LocalDateTime resolvedAt,
                              Double hoursToResolve) {}

    public record Fleet(long activeVehicles, long online, long delayed, long offline, long noData,
                        long studentsOnBoard, List<VehicleState> vehicles) {}

    public record VehicleState(Long vehicleId, String registrationNumber, String vehicleType, String routeName,
                               String driverName, String state, String lastStatus, LocalDateTime lastSeen,
                               Long minutesAgo, Double latitude, Double longitude) {}
}
