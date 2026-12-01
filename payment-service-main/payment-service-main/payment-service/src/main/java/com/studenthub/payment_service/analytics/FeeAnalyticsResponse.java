package com.studenthub.payment_service.analytics;

import java.time.LocalDate;
import java.util.List;

/**
 * Everything the management portal's fee screens need, for one academic year, in one response.
 *
 * Conventions (all amounts in rupees):
 *  - target      = sum of invoice totalAmount (net payable, after discounts)
 *  - gross       = sum of feeStructure.amount (before discounts)
 *  - collected   = per invoice: totalAmount if PAID, else SUCCESS payments (capped at totalAmount)
 *  - outstanding = target - collected
 *  - "due"       = invoices whose dueDate is on or before asOf
 *  - monthly / category / forecast rows group invoices by their DUE month, so expected vs collected
 *    compares like with like ("of what fell due in July, how much has been paid")
 */
public record FeeAnalyticsResponse(
        String academicYear,
        List<String> academicYears,
        LocalDate asOf,
        Summary summary,
        List<MonthRow> monthly,
        List<CategoryRow> categories,
        List<ForecastRow> forecastRows,
        Timing timing,
        List<ModeRow> modes,
        List<LateRow> lateTrend,
        List<DefaulterRow> defaulters,
        List<BehaviourRow> behaviour,
        Discounts discounts
) {
    public record Summary(double gross, double discount, double target, double collected, double outstanding,
                          double dueToDate, double collectedOnDue, double collectionRatePct,
                          double expectedThisMonth, double collectedThisMonth, double projectedYearEnd,
                          double overdueAmount, long overdueInvoices, long invoiceCount, long studentCount) {}

    public record MonthRow(String month, String label, double expected, double collected, double outstanding,
                           boolean past) {}

    public record CategoryRow(String feeType, double target, double due, double collected, double outstanding,
                              double varianceOnDue) {}

    public record ForecastRow(String month, String label, String feeType, double expected, double collected,
                              double variance, Double accuracyPct) {}

    /** Payments only (SUCCESS transactions). early = 7+ days before due, onTime = 0-6 days before, late = after due. */
    public record Timing(long early, long onTime, long late, long paidWithoutRecord) {}

    public record ModeRow(String mode, long count, double amount) {}

    public record LateRow(String month, String label, long count) {}

    public record DefaulterRow(Long studentId, LocalDate overdueSince, double overdueAmount, long overdueInvoices,
                               long latePayments, long failedAttempts, boolean repeat) {}

    public record BehaviourRow(Long studentId, long payments, double avgDaysFromDue, String topMode, String tag) {}

    public record Discounts(double total, long students, double pctOfGross, String topCategory,
                            List<DiscountCategoryRow> byCategory, List<DiscountRow> rows) {}

    public record DiscountCategoryRow(String criteria, long students, double amount) {}

    public record DiscountRow(Long studentId, Long invoiceId, String feeType, String policyName, String criteria,
                              double percentage, double amount) {}
}
