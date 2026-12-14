package com.studenthub.student_info_service.analytics;

import java.time.LocalDate;
import java.util.List;

/**
 * Management / Super Admin enrollment analytics for one academic year (1 April to 31 March).
 *
 * Definitions (asOf = today, or 31 March for a finished year):
 *  - archived students are left out everywhere (archiving is the admin's "delete")
 *  - on the roll on day D = admitted on or before D and not left on or before D
 *  - strength          = on the roll at asOf; strengthYearAgo = on the roll on the same date one year earlier
 *  - admissions        = admission date between 1 April and asOf; admissionsPrevPeriod = same span a year earlier
 *  - leavers           = leaving date between 1 April and asOf
 *  - retention         = of the students on the roll on 31 March before the year, % still on the roll at asOf
 *  - fill %            = students / capacity, for classes that have a capacity set;
 *                        class flags: OVER (> 100%), FULL (100%), UNDER (< 60%), OK, NO_CAPACITY
 *  - classes use each student's current grade and section (grade history is not stored)
 */
public record EnrollmentAnalyticsResponse(
        String academicYear,
        String previousAcademicYear,
        LocalDate from,
        LocalDate asOf,
        boolean yearComplete,
        Summary summary,
        List<Month> months,
        List<ClassRow> classes,
        List<GradeRow> grades,
        List<ReasonCount> leaversByReason,
        List<GradeCount> leaversByGrade,
        List<Leaver> leavers,
        List<String> notes
) {
    public record Summary(long strength, long strengthYearAgo, long netGrowth, Double netGrowthPct,
                          long admissions, long admissionsPrevPeriod, long leavers,
                          long openingStrength, long retained, Double retentionPct,
                          long boys, long girls, long otherGender,
                          long totalCapacity, long seatedInCappedClasses, Double fillPct,
                          long classesWithoutCapacity, long fullClasses, long overClasses, long underfilledClasses) {}

    /** past = the month has started by asOf; partial = asOf falls inside it */
    public record Month(String month, String label, boolean past, boolean partial,
                        long admissions, long admissionsPrevYear, long leavers, long net, Long strengthAtEnd) {}

    public record ClassRow(String gradeLevel, String section, long boys, long girls, long other, long total,
                           Long classCapacityId, Integer capacity, Double fillPct, String flag) {}

    public record GradeRow(String gradeLevel, long boys, long girls, long other, long total,
                           Integer capacity, Double fillPct, long admissions, long leavers) {}

    public record ReasonCount(String reason, long count) {}

    public record GradeCount(String gradeLevel, long count) {}

    /** dateEstimated = no leaving date was recorded (older data), so the record's last update is used */
    public record Leaver(Long studentId, String name, String admissionNumber, String gradeLevel, String section,
                         String gender, LocalDate admissionDate, LocalDate exitDate, String exitReason, String status,
                         boolean dateEstimated) {}
}
