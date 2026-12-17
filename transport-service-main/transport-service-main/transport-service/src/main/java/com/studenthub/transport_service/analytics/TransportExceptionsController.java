package com.studenthub.transport_service.analytics;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

/** Transport exceptions for the management "Exceptions" page (read through the student-service). Read-only. */
@RestController
@RequestMapping("/api/exceptions/transport")
public class TransportExceptionsController {

    private final TransportExceptionsService service;

    public TransportExceptionsController(TransportExceptionsService service) {
        this.service = service;
    }

    /** @param asOf treat this moment as "now" (for reports and tests); defaults to now */
    @GetMapping
    public ServiceExceptions get(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime asOf) {
        return service.find(asOf != null ? asOf : LocalDateTime.now());
    }
}
