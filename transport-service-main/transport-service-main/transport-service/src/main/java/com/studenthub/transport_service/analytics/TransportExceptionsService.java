package com.studenthub.transport_service.analytics;

import com.studenthub.transport_service.data.model.*;
import com.studenthub.transport_service.data.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Management "Exceptions": transport problems that need attention. Riders = students with an assignment active today.
 *
 *  TR_OVER_CAPACITY       a vehicle with more riders than seats. HIGH
 *  TR_VEHICLE_INACTIVE    an INACTIVE vehicle that still has riders. HIGH
 *  TR_NO_DRIVER           a vehicle with riders but no driver, or an inactive one. HIGH
 *  TR_ROUTE_NO_VEHICLE    a route without a vehicle. HIGH if students are assigned to it, else LOW
 *  TR_INCIDENT_OPEN       a HIGH-severity incident open for more than 24 h (HIGH), or any incident open more than 7 days (MEDIUM)
 *
 * facts: activeRiders = {studentId: "route (vehicle)"} for the student-service's "left but still on transport" check
 */
@Service
public class TransportExceptionsService {

    private final VehicleRepository vehicleRepository;
    private final TransportRouteRepository routeRepository;
    private final StudentTransportAssignmentRepository assignmentRepository;
    private final IncidentRepository incidentRepository;

    public TransportExceptionsService(VehicleRepository vehicleRepository, TransportRouteRepository routeRepository,
                                      StudentTransportAssignmentRepository assignmentRepository, IncidentRepository incidentRepository) {
        this.vehicleRepository = vehicleRepository;
        this.routeRepository = routeRepository;
        this.assignmentRepository = assignmentRepository;
        this.incidentRepository = incidentRepository;
    }

    @Transactional(readOnly = true)
    public ServiceExceptions find(LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        List<StudentTransportAssignment> active = assignmentRepository.findAll().stream()
                .filter(a -> a.getEffectiveFrom() == null || !a.getEffectiveFrom().isAfter(today))
                .filter(a -> a.getEffectiveTo() == null || !a.getEffectiveTo().isBefore(today)).toList();
        Map<Long, Long> ridersByVehicle = active.stream().filter(a -> a.getVehicle() != null)
                .collect(Collectors.groupingBy(a -> a.getVehicle().getVehicleId(), Collectors.counting()));
        Map<Long, Long> ridersByRoute = active.stream().filter(a -> a.getRoute() != null)
                .collect(Collectors.groupingBy(a -> a.getRoute().getRouteId(), Collectors.counting()));
        List<ExceptionItem> items = new ArrayList<>();

        for (Vehicle v : vehicleRepository.findAll()) {
            long riders = ridersByVehicle.getOrDefault(v.getVehicleId(), 0L);
            if (riders == 0) continue;
            String reg = v.getRegistrationNumber();
            if (v.getCapacity() != null && riders > v.getCapacity()) {
                items.add(new ExceptionItem("TR_OVER_CAPACITY", "HIGH", reg + " has " + riders + " riders for " + v.getCapacity() + (v.getCapacity() == 1 ? " seat" : " seats"),
                        (riders - v.getCapacity()) + " more students than seats · move riders or use a bigger vehicle",
                        null, "VEHICLE", v.getVehicleId(), null, null, null));
            }
            if (v.getStatus() == VehicleStatus.INACTIVE) {
                items.add(new ExceptionItem("TR_VEHICLE_INACTIVE", "HIGH", reg + " is inactive but has " + riders + (riders == 1 ? " rider" : " riders"),
                        "Students are still assigned to a vehicle marked INACTIVE", null, "VEHICLE", v.getVehicleId(), null, null, null));
            }
            Driver d = v.getDriver();
            if (d == null || d.getEmploymentStatus() == EmploymentStatus.INACTIVE) {
                items.add(new ExceptionItem("TR_NO_DRIVER", "HIGH", reg + (d == null ? " has no driver" : " has an inactive driver"),
                        riders + (riders == 1 ? " student rides" : " students ride") + " this vehicle" + (d == null ? "" : " · driver " + d.getFullName() + " is INACTIVE"),
                        null, "VEHICLE", v.getVehicleId(), null, null, null));
            }
        }

        for (TransportRoute r : routeRepository.findAll()) {
            if (r.getVehicle() != null) continue;
            long riders = ridersByRoute.getOrDefault(r.getRouteId(), 0L);
            items.add(new ExceptionItem("TR_ROUTE_NO_VEHICLE", riders > 0 ? "HIGH" : "LOW", r.getRouteName() + " has no vehicle",
                    riders > 0 ? riders + (riders == 1 ? " student is" : " students are") + " assigned to this route" : "No students assigned yet",
                    null, "ROUTE", r.getRouteId(), null, null, null));
        }

        for (Incident i : incidentRepository.findAll()) {
            if (i.getStatus() != IncidentStatus.OPEN || i.getOccurredAt() == null || i.getOccurredAt().isAfter(now)) continue;
            Duration open = Duration.between(i.getOccurredAt(), now);
            String sev = i.getSeverity() == IncidentSeverity.HIGH && open.toHours() >= 24 ? "HIGH" : open.toDays() > 7 ? "MEDIUM" : null;
            if (sev == null) continue;
            String where = i.getRoute() != null ? i.getRoute().getRouteName() : i.getVehicle() != null ? i.getVehicle().getRegistrationNumber() : "Transport";
            long days = open.toDays();
            items.add(new ExceptionItem("TR_INCIDENT_OPEN", sev,
                    i.getSeverity() + " incident open for " + (days >= 1 ? days + (days == 1 ? " day" : " days") : open.toHours() + " h"),
                    where + " · " + i.getType() + " · " + i.getDescription(),
                    null, "INCIDENT", i.getIncidentId(), null, days, i.getOccurredAt().toLocalDate()));
        }

        Map<Long, String> riders = new TreeMap<>();
        for (StudentTransportAssignment a : active) {
            String route = a.getRoute() != null ? a.getRoute().getRouteName() : "route";
            riders.put(a.getStudentId(), route + (a.getVehicle() != null ? " (" + a.getVehicle().getRegistrationNumber() + ")" : ""));
        }
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("activeRiders", riders);
        return new ServiceExceptions("transport", now, items, facts);
    }
}
