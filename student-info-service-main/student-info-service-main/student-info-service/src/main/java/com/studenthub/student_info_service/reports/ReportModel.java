package com.studenthub.student_info_service.reports;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One report, independent of format: each report is built once as this model, then rendered to Excel or PDF.
 * Cell values: Number for numbers, LocalDate / LocalDateTime for dates, anything else is shown as text; null = blank.
 */
public record ReportModel(String key, String title, String subtitle, String period, LocalDateTime generatedAt,
                          List<Kpi> kpis, List<Section> sections, List<String> notes) {

    public enum Kind { TEXT, INT, DECIMAL, INR, PCT, DATE, DATETIME }

    public record Kpi(String label, String value) {}

    public record Column(String header, Kind kind) {}

    public record Section(String heading, List<Column> columns, List<List<Object>> rows, String emptyText) {}

    public static Column col(String header, Kind kind) {
        return new Column(header, kind);
    }

    public static Column text(String header) {
        return new Column(header, Kind.TEXT);
    }

    public static List<Object> row(Object... cells) {
        return new ArrayList<>(Arrays.asList(cells));
    }
}
