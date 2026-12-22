package com.studenthub.student_info_service.reports;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Shared text formatting for KPI values and PDF cells (Indian digit grouping). */
final class ReportFormat {

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.ENGLISH);

    private ReportFormat() {}

    /** 285300 -> "2,85,300", 5278050 -> "52,78,050" (Indian grouping; java.text.NumberFormat can't group unevenly) */
    static String grouped(double v) {
        double amount = v;
        long n = Math.round(Math.abs(amount));
        String s = Long.toString(n);
        if (s.length() > 3) {
            StringBuilder head = new StringBuilder(s.substring(0, s.length() - 3));
            for (int i = head.length() - 2; i > 0; i -= 2) head.insert(i, ',');
            s = head + "," + s.substring(s.length() - 3);
        }
        return (v < 0 && n != 0 ? "-" : "") + s;
    }

    /** Excel can show the rupee sign; the PDF base fonts cannot, so PDFs use "Rs". */
    static String inr(double v, boolean pdf) {
        return (v < 0 ? "-" : "") + (pdf ? "Rs " : "₹") + grouped(Math.abs(v));
    }

    static String pct(double v) {
        return (Math.round(v * 10) / 10.0 + "").replaceAll("\\.0$", "") + "%";
    }

    static String decimal(double v) {
        return (Math.round(v * 10) / 10.0 + "").replaceAll("\\.0$", "");
    }

    static String cell(Object v, ReportModel.Kind kind, boolean pdf) {
        if (v == null) return "";
        if (v instanceof LocalDateTime t) return t.format(DATETIME);
        if (v instanceof LocalDate d) return d.format(DATE);
        if (v instanceof Number n) {
            return switch (kind) {
                case INR -> inr(n.doubleValue(), pdf);
                case PCT -> pct(n.doubleValue());
                case DECIMAL -> decimal(n.doubleValue());
                case INT -> grouped(n.doubleValue());
                default -> String.valueOf(v);
            };
        }
        return String.valueOf(v);
    }
}
