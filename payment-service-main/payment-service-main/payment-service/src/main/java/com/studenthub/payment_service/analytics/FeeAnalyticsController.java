package com.studenthub.payment_service.analytics;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/** Management / Super Admin: fee analytics & forecasting for one academic year. Read-only. */
@RestController
@RequestMapping("/api/analytics/fee")
public class FeeAnalyticsController {

    private final FeeAnalyticsService service;

    public FeeAnalyticsController(FeeAnalyticsService service) {
        this.service = service;
    }

    /**
     * @param academicYear e.g. "2026-27"; defaults to the year containing asOf (or the latest year with data)
     * @param asOf         the "today" used for due/overdue/this-month; defaults to today (handy for testing)
     */
    @GetMapping
    public FeeAnalyticsResponse get(@RequestParam(required = false) String academicYear,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return service.analyse(academicYear, asOf != null ? asOf : LocalDate.now());
    }
}
