package com.studenthub.student_info_service.analytics;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

/** Management / Super Admin: everything that needs attention across students, fees, transport and communication. Read-only. */
@RestController
@RequestMapping("/api/analytics/exceptions")
public class ExceptionsController {

    private final ExceptionsService service;

    public ExceptionsController(ExceptionsService service) {
        this.service = service;
    }

    /** @param asOf treat this moment as "now" (passed on to the other services); defaults to now */
    @GetMapping
    public ExceptionsResponse get(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime asOf) {
        return service.report(asOf);
    }
}
