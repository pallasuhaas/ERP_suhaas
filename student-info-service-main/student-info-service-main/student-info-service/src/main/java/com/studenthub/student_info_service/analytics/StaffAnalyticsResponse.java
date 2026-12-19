package com.studenthub.student_info_service.analytics;

import java.time.LocalDate;
import java.util.List;

/**
 * Management / Super Admin staff analytics for one academic year (1 April to 31 March).
 *
 * Definitions (asOf = today, or 31 March for a finished year):
 *  - on staff on day D    = joined on or before D and not left on or before D
 *  - headcount            = on staff at asOf; headcountYearAgo = on staff on the same date a year earlier
 *  - studentsPerTeacher   = students on roll at asOf (same rule as Enrollment Analytics) / teaching staff on staff at asOf
 *  - joined / left        = joining / leaving date between 1 April and asOf
 *  - attrition            = leavers this year / headcount on 31 March before the year
 *  - tenure               = years from joining to asOf, averaged over the current headcount
 */
public record StaffAnalyticsResponse(
        String academicYear,
        String previousAcademicYear,
        LocalDate from,
        LocalDate asOf,
        boolean yearComplete,
        Summary summary,
        List<Month> months,
        List<Group> byDepartment,
        List<Group> byDesignation,
        List<ReasonCount> leaversByReason,
        List<StaffRow> staff,
        List<String> notes
) {
    public record Summary(long headcount, long teaching, long nonTeaching, long headcountYearAgo,
                          long studentsOnRoll, Double studentsPerTeacher,
                          long joined, long left, long openingHeadcount, Double attritionPct, Double avgTenureYears,
                          long male, long female, long otherGender) {}

    /** past = the month has started by asOf; partial = asOf falls inside it */
    public record Month(String month, String label, boolean past, boolean partial, long joined, long left, Long headcountAtEnd) {}

    public record Group(String name, long total, long teaching, long nonTeaching) {}

    public record ReasonCount(String reason, long count) {}

    /** Everyone on staff at asOf plus everyone who left during the year */
    public record StaffRow(Long staffId, String employeeCode, String name, String staffType, String department, String designation,
                           String gender, LocalDate joiningDate, LocalDate exitDate, String exitReason, String status,
                           Double tenureYears, boolean joinedThisYear, boolean leftThisYear) {}
}
