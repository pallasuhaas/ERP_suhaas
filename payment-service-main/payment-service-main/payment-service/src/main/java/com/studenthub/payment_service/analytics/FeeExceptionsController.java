package com.studenthub.payment_service.analytics;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

/** Fee exceptions for the management "Exceptions" page (read through the student-service). Read-only. */
@RestController
@RequestMapping("/api/exceptions/fee")
public class FeeExceptionsController {

    private final FeeExceptionsService service;

    public FeeExceptionsController(FeeExceptionsService service) {
        this.service = service;
    }

    /** @param asOf treat this moment as "now" (for reports and tests); defaults to now */
    @GetMapping
    public ServiceExceptions get(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime asOf) {
        return service.find(asOf != null ? asOf : LocalDateTime.now());
    }
}
