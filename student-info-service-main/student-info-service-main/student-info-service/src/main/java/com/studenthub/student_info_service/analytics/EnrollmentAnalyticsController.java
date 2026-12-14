package com.studenthub.student_info_service.analytics;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/** Management / Super Admin: student strength, admissions, leavers and class fill for one academic year. Read-only. */
@RestController
@RequestMapping("/api/analytics/enrollment")
public class EnrollmentAnalyticsController {

    private final EnrollmentAnalyticsService service;

    public EnrollmentAnalyticsController(EnrollmentAnalyticsService service) {
        this.service = service;
    }

    /**
     * @param academicYear e.g. "2026-27"; defaults to the year containing asOf
     * @param asOf         the "today" used for cut-offs (for testing and reports); defaults to today
     */
    @GetMapping
    public EnrollmentAnalyticsResponse get(@RequestParam(required = false) String academicYear,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return service.analyse(academicYear, asOf != null ? asOf : LocalDate.now());
    }
}
