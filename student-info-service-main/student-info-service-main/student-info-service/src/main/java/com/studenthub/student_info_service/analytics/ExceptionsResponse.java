package com.studenthub.student_info_service.analytics;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Management / Super Admin "Exceptions": everything that breaks a rule or needs follow-up, across all services.
 * Archived students are left out. Each check's rule is in its description (see ExceptionsService.CHECKS).
 */
public record ExceptionsResponse(LocalDateTime asOf, Summary summary, List<Source> sources, List<Check> checks, List<Item> items,
                                 List<String> notes) {

    /** amountAtRisk = unpaid money on overdue invoices (all years) */
    public record Summary(long total, long high, long medium, long low, double amountAtRisk, long studentsAffected,
                          long checks, long checksPassing, long checksUnavailable) {}

    public record Source(String name, String label, boolean ok, String message) {}

    /** available = false when a service it needs could not be read */
    public record Check(String code, String category, String label, String description, boolean available,
                        long count, long high, long medium, long low, double amount) {}

    public record Item(String id, String code, String category, String severity, String title, String detail,
                       Long studentId, String studentName, String admissionNumber, String className, String studentStatus,
                       String entityType, Long entityId, Double amount, Long ageDays, LocalDate since) {}
}
