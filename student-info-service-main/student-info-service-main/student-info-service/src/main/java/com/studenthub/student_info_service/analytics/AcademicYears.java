package com.studenthub.student_info_service.analytics;

import java.time.LocalDate;

/** Public access to the academic-year rules (April to March) for code outside the analytics package. */
public final class AcademicYears {

    private AcademicYears() {}

    /** Dec 2026 -> "2026-27" */
    public static String current(LocalDate today) {
        return EnrollmentAnalyticsService.academicYearOf(today);
    }

    /** returns the year trimmed; 400 if it isn't like 2026-27 or hasn't started yet */
    public static String validate(String year, LocalDate today) {
        EnrollmentAnalyticsService.parseYear(year, today);
        return year.trim();
    }
}
