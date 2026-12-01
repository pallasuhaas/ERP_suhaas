package com.studenthub.transport_service.analytics;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

/** Management / Super Admin: transport performance for one academic year. Read-only. */
@RestController
@RequestMapping("/api/analytics/transport")
public class TransportAnalyticsController {

    private final TransportAnalyticsService service;

    public TransportAnalyticsController(TransportAnalyticsService service) {
        this.service = service;
    }

    /**
     * @param academicYear e.g. "2026-27"; defaults to the year containing asOf
     * @param asOf         the "now" used for live status, last-30-days and month cut-offs; defaults to now
     */
    @GetMapping
    public TransportAnalyticsResponse get(@RequestParam(required = false) String academicYear,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime asOf) {
        return service.analyse(academicYear, asOf != null ? asOf : LocalDateTime.now());
    }
}
