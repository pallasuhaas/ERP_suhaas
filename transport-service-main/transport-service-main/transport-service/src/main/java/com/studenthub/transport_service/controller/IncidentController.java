package com.studenthub.transport_service.controller;

import jakarta.validation.Valid;
import com.studenthub.transport_service.data.model.Incident;
import com.studenthub.transport_service.service.IncidentService;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/incidents")
public class IncidentController {

    private final IncidentService service;

    public IncidentController(IncidentService service) {
        this.service = service;
    }

    @GetMapping
    public List<Incident> getAll() {
        return service.getAll();
    }

    @GetMapping("/{id}")
    public Incident getById(@PathVariable Long id) {
        return service.getById(id);
    }

    @PostMapping
    public Incident create(@RequestParam(required = false) Long vehicleId,
                           @RequestParam(required = false) Long routeId,
                           @Valid @RequestBody Incident incident) {
        return service.create(vehicleId, routeId, incident);
    }

    @PutMapping("/{id}")
    public Incident update(@PathVariable Long id, @Valid @RequestBody Incident incident) {
        return service.update(id, incident);
    }

    /** body (optional): {"notes": "...", "resolvedAt": "2026-09-14T13:00:00"} — resolvedAt defaults to now */
    @PatchMapping("/{id}/resolve")
    public Incident resolve(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        String at = body == null ? null : body.get("resolvedAt");
        LocalDateTime when;
        try {
            when = at == null || at.isBlank() ? null : LocalDateTime.parse(at);
        } catch (java.time.format.DateTimeParseException e) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "resolvedAt must look like 2026-09-14T13:00:00.");
        }
        return service.resolve(id, body == null ? null : body.get("notes"), when);
    }

    @PatchMapping("/{id}/reopen")
    public Incident reopen(@PathVariable Long id) {
        return service.reopen(id);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}
