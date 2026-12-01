package com.studenthub.transport_service.service;

import com.studenthub.transport_service.data.model.Incident;
import com.studenthub.transport_service.data.model.IncidentStatus;
import com.studenthub.transport_service.data.repository.IncidentRepository;
import com.studenthub.transport_service.data.repository.TransportRouteRepository;
import com.studenthub.transport_service.data.repository.VehicleRepository;
import com.studenthub.transport_service.exception.ResourceNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class IncidentService {

    private final IncidentRepository repository;
    private final VehicleRepository vehicleRepository;
    private final TransportRouteRepository routeRepository;

    public IncidentService(IncidentRepository repository, VehicleRepository vehicleRepository,
                           TransportRouteRepository routeRepository) {
        this.repository = repository;
        this.vehicleRepository = vehicleRepository;
        this.routeRepository = routeRepository;
    }

    public List<Incident> getAll() {
        return repository.findAllByOrderByOccurredAtDesc();
    }

    public Incident getById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Incident not found with id: " + id));
    }

    /** At least one of vehicle / route identifies where it happened. */
    public Incident create(Long vehicleId, Long routeId, Incident incident) {
        if (vehicleId == null && routeId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give a vehicleId or a routeId for the incident.");
        }
        if (vehicleId != null) {
            incident.setVehicle(vehicleRepository.findById(vehicleId)
                    .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found with id: " + vehicleId)));
        }
        if (routeId != null) {
            incident.setRoute(routeRepository.findById(routeId)
                    .orElseThrow(() -> new ResourceNotFoundException("TransportRoute not found with id: " + routeId)));
        }
        incident.setStatus(IncidentStatus.OPEN);
        incident.setResolvedAt(null);
        return repository.save(incident);
    }

    public Incident update(Long id, Incident updated) {
        Incident existing = getById(id);
        existing.setOccurredAt(updated.getOccurredAt());
        existing.setType(updated.getType());
        existing.setSeverity(updated.getSeverity());
        existing.setDescription(updated.getDescription());
        existing.setReportedBy(updated.getReportedBy());
        return repository.save(existing);
    }

    /** resolvedAt defaults to now; it may be given when the resolution is recorded later (between occurredAt and now). */
    public Incident resolve(Long id, String notes, LocalDateTime resolvedAt) {
        Incident existing = getById(id);
        if (existing.getStatus() == IncidentStatus.RESOLVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Incident is already resolved.");
        }
        LocalDateTime when = resolvedAt != null ? resolvedAt : LocalDateTime.now();
        if (when.isBefore(existing.getOccurredAt()) || when.isAfter(LocalDateTime.now().plusMinutes(1))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "resolvedAt must be between the incident time and now.");
        }
        existing.setStatus(IncidentStatus.RESOLVED);
        existing.setResolvedAt(when);
        existing.setResolutionNotes(notes);
        return repository.save(existing);
    }

    public Incident reopen(Long id) {
        Incident existing = getById(id);
        existing.setStatus(IncidentStatus.OPEN);
        existing.setResolvedAt(null);
        return repository.save(existing);
    }

    public void delete(Long id) {
        repository.delete(getById(id));
    }
}
