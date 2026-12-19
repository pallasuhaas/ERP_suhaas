package com.studenthub.student_info_service.reports;

import com.studenthub.student_info_service.reports.ReportModel.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Report -> .xlsx: a Summary sheet (title, period, KPIs, notes) and one sheet per section with a frozen, filterable header. */
@Component
public class XlsxRenderer {

    /** Indian digit grouping: 1,00,000 and 1,00,00,000 */
    private static final String INR_FORMAT = "[>=10000000]\"₹\"##\\,##\\,##\\,##0;[>=100000]\"₹\"##\\,##\\,##0;\"₹\"##,##0";

    public byte[] render(ReportModel m) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            summary(wb, st, m);
            Set<String> used = new HashSet<>(Set.of("summary"));
            for (Section s : m.sections()) table(wb, st, s, used);
            wb.getProperties().getCoreProperties().setTitle(m.title());
            wb.getProperties().getCoreProperties().setCreator("SchoolHub");
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void summary(Workbook wb, Styles st, ReportModel m) {
        Sheet sh = wb.createSheet("Summary");
        int r = 0;
        put(sh, r++, 0, m.title(), st.title);
        put(sh, r++, 0, m.subtitle(), st.muted);
        put(sh, r++, 0, m.period() + " · generated " + m.generatedAt().format(ReportFormat.DATETIME), st.muted);
        r++;
        if (!m.kpis().isEmpty()) {
            put(sh, r, 0, "Measure", st.header);
            put(sh, r++, 1, "Value", st.header);
            for (Kpi k : m.kpis()) {
                put(sh, r, 0, k.label(), null);
                put(sh, r++, 1, k.value(), st.bold);
            }
            r++;
        }
        if (!m.sections().isEmpty()) {
            put(sh, r++, 0, "Sheets in this file", st.bold);
            for (Section s : m.sections()) put(sh, r++, 0, "• " + s.heading() + " (" + s.rows().size() + (s.rows().size() == 1 ? " row)" : " rows)"), null);
            r++;
        }
        for (String n : m.notes()) put(sh, r++, 0, n, st.muted);
        sh.setColumnWidth(0, 46 * 256);
        sh.setColumnWidth(1, 28 * 256);
    }

    private void table(Workbook wb, Styles st, Section s, Set<String> used) {
        Sheet sh = wb.createSheet(sheetName(s.heading(), used));
        List<Column> cols = s.columns();
        int[] width = new int[cols.size()];
        Row head = sh.createRow(0);
        for (int c = 0; c < cols.size(); c++) {
            Cell cell = head.createCell(c);
            cell.setCellValue(cols.get(c).header());
            cell.setCellStyle(st.header);
            width[c] = cols.get(c).header().length() + 2;
        }
        int r = 1;
        for (List<Object> values : s.rows()) {
            Row row = sh.createRow(r++);
            for (int c = 0; c < cols.size(); c++) {
                Object v = c < values.size() ? values.get(c) : null;
                Kind kind = cols.get(c).kind();
                Cell cell = row.createCell(c);
                if (v == null) continue;
                if (v instanceof Number n && kind != Kind.TEXT) {
                    cell.setCellValue(n.doubleValue());
                    cell.setCellStyle(st.forKind(kind));
                } else if (v instanceof LocalDateTime t) {
                    cell.setCellValue(t);
                    cell.setCellStyle(st.datetime);
                } else if (v instanceof LocalDate d) {
                    cell.setCellValue(d);
                    cell.setCellStyle(st.date);
                } else {
                    cell.setCellValue(String.valueOf(v));
                }
                width[c] = Math.max(width[c], ReportFormat.cell(v, kind, false).length() + 2);
            }
        }
        if (s.rows().isEmpty()) put(sh, 1, 0, s.emptyText() == null ? "Nothing to show." : s.emptyText(), st.muted);
        for (int c = 0; c < cols.size(); c++) sh.setColumnWidth(c, Math.min(60, Math.max(8, width[c])) * 256);
        sh.createFreezePane(0, 1);
        if (!s.rows().isEmpty()) sh.setAutoFilter(new CellRangeAddress(0, s.rows().size(), 0, cols.size() - 1));
    }

    private static void put(Sheet sh, int r, int c, String value, CellStyle style) {
        Row row = sh.getRow(r) != null ? sh.getRow(r) : sh.createRow(r);
        Cell cell = row.createCell(c);
        cell.setCellValue(value == null ? "" : value);
        if (style != null) cell.setCellStyle(style);
    }

    /** Excel sheet names: at most 31 characters, no []:*?/\ and unique */
    static String sheetName(String heading, Set<String> used) {
        String base = WorkbookUtil.createSafeSheetName(heading == null || heading.isBlank() ? "Sheet" : heading);
        if (base.length() > 28) base = base.substring(0, 28).trim();
        String name = base;
        for (int i = 2; used.contains(name.toLowerCase(Locale.ROOT)); i++) name = base + " " + i;
        used.add(name.toLowerCase(Locale.ROOT));
        return name;
    }

    private static final class Styles {
        final CellStyle title, muted, bold, header, integer, decimal, inr, pct, date, datetime;

        Styles(Workbook wb) {
            DataFormat df = wb.createDataFormat();
            Font big = wb.createFont(); big.setBold(true); big.setFontHeightInPoints((short) 14);
            Font b = wb.createFont(); b.setBold(true);
            Font grey = wb.createFont(); grey.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
            title = wb.createCellStyle(); title.setFont(big);
            muted = wb.createCellStyle(); muted.setFont(grey);
            bold = wb.createCellStyle(); bold.setFont(b);
            header = wb.createCellStyle(); header.setFont(b);
            header.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.setBorderBottom(BorderStyle.THIN);
            integer = fmt(wb, df, "#,##0");
            decimal = fmt(wb, df, "0.0");
            inr = fmt(wb, df, INR_FORMAT);
            pct = fmt(wb, df, "0.0\"%\"");
            date = fmt(wb, df, "dd-mmm-yyyy");
            datetime = fmt(wb, df, "dd-mmm-yyyy hh:mm");
        }

        private static CellStyle fmt(Workbook wb, DataFormat df, String pattern) {
            CellStyle s = wb.createCellStyle();
            s.setDataFormat(df.getFormat(pattern));
            return s;
        }

        CellStyle forKind(Kind k) {
            return switch (k) {
                case INT -> integer;
                case DECIMAL -> decimal;
                case INR -> inr;
                case PCT -> pct;
                case DATE -> date;
                case DATETIME -> datetime;
                default -> null;
            };
        }
    }
}
