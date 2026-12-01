package com.studenthub.transport_service.data.repository;

import com.studenthub.transport_service.data.model.Incident;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IncidentRepository extends JpaRepository<Incident, Long> {
    List<Incident> findAllByOrderByOccurredAtDesc();
    long countByVehicleVehicleId(Long vehicleId);
    long countByRouteRouteId(Long routeId);
}
