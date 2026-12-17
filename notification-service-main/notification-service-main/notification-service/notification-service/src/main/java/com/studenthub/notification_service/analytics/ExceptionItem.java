package com.studenthub.notification_service.analytics;

import java.time.LocalDate;

/**
 * One thing that needs attention. The same shape is returned by every service's /api/exceptions endpoint;
 * the student-service adds the category, label and student name.
 *
 * @param code       which check found it, e.g. FEE_OVERDUE
 * @param severity   HIGH, MEDIUM or LOW
 * @param entityType what entityId refers to: INVOICE, STUDENT, ...
 * @param amount     money involved, if any
 * @param ageDays    how long it has been a problem, if known
 * @param since      when it started (due date, event date ...)
 */
public record ExceptionItem(String code, String severity, String title, String detail, Long studentId,
                            String entityType, Long entityId, Double amount, Long ageDays, LocalDate since) {}
