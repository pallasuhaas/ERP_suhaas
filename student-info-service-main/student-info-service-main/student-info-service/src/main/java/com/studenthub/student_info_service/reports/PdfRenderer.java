package com.studenthub.student_info_service.reports;

import com.lowagie.text.*;
import com.lowagie.text.pdf.*;
import com.studenthub.student_info_service.reports.ReportModel.Column;
import com.studenthub.student_info_service.reports.ReportModel.Kind;
import com.studenthub.student_info_service.reports.ReportModel.Kpi;
import com.studenthub.student_info_service.reports.ReportModel.Section;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.List;

/** Report -> printable PDF: A4 landscape, title block, KPI grid, tables with repeating headers, page footer. */
@Component
public class PdfRenderer {

    private static final Color INK = new Color(0x1f, 0x23, 0x2b);
    private static final Color MUTED = new Color(0x6b, 0x70, 0x7a);
    private static final Color RULE = new Color(0xdd, 0xdf, 0xe4);
    private static final Color HEAD_BG = new Color(0xee, 0xf0, 0xf4);
    private static final Color ZEBRA = new Color(0xfa, 0xfa, 0xfc);

    private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, INK);
    private static final Font SUB = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, MUTED);
    private static final Font H2 = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11.5f, INK);
    private static final Font KPI_LABEL = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, MUTED);
    private static final Font KPI_VALUE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, INK);
    private static final Font TH = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.5f, INK);
    private static final Font TD = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, INK);
    private static final Font NOTE = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 7.5f, MUTED);

    public byte[] render(ReportModel m) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 32, 32, 34, 40);
        PdfWriter writer = PdfWriter.getInstance(doc, out);
        writer.setPageEvent(new Footer(m.title()));
        doc.addTitle(m.title());
        doc.addCreator("SchoolHub");
        doc.open();

        doc.add(new Paragraph("SchoolHub", FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8, MUTED)));
        doc.add(new Paragraph(m.title(), TITLE));
        Paragraph sub = new Paragraph(m.subtitle() + "  ·  " + m.period() + "  ·  generated " + m.generatedAt().format(ReportFormat.DATETIME), SUB);
        sub.setSpacingAfter(10);
        doc.add(sub);

        if (!m.kpis().isEmpty()) doc.add(kpiGrid(m.kpis()));

        for (Section s : m.sections()) {
            Paragraph h = new Paragraph(s.heading(), H2);
            h.setSpacingBefore(12);
            h.setSpacingAfter(5);
            doc.add(h);
            doc.add(table(s));
        }

        if (!m.notes().isEmpty()) {
            Paragraph gap = new Paragraph(" ");
            doc.add(gap);
            for (String n : m.notes()) doc.add(new Paragraph("• " + n, NOTE));
        }
        doc.close();
        return out.toByteArray();
    }

    private static PdfPTable kpiGrid(List<Kpi> kpis) {
        int cols = Math.min(4, kpis.size());
        PdfPTable t = new PdfPTable(cols);
        t.setWidthPercentage(100);
        t.setSpacingAfter(4);
        for (Kpi k : kpis) {
            PdfPCell c = new PdfPCell();
            c.setBorderColor(RULE);
            c.setPadding(7);
            c.addElement(new Paragraph(k.label().toUpperCase(), KPI_LABEL));
            c.addElement(new Paragraph(k.value().replace("₹", "Rs "), KPI_VALUE));
            t.addCell(c);
        }
        for (int i = kpis.size() % cols; i != 0 && i < cols; i++) {
            PdfPCell blank = new PdfPCell();
            blank.setBorder(Rectangle.NO_BORDER);
            t.addCell(blank);
        }
        return t;
    }

    private static PdfPTable table(Section s) {
        List<Column> cols = s.columns();
        PdfPTable t = new PdfPTable(cols.size());
        t.setWidthPercentage(100);
        t.setWidths(widths(s));
        t.setHeaderRows(1);
        t.setSplitLate(false);
        for (Column c : cols) {
            PdfPCell cell = new PdfPCell(new Phrase(c.header(), TH));
            cell.setBackgroundColor(HEAD_BG);
            cell.setBorderColor(RULE);
            cell.setPadding(4);
            cell.setHorizontalAlignment(numeric(c.kind()) ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
            t.addCell(cell);
        }
        if (s.rows().isEmpty()) {
            PdfPCell cell = new PdfPCell(new Phrase(s.emptyText() == null ? "Nothing to show." : s.emptyText(), NOTE));
            cell.setColspan(cols.size());
            cell.setPadding(6);
            cell.setBorderColor(RULE);
            t.addCell(cell);
            return t;
        }
        int r = 0;
        for (List<Object> values : s.rows()) {
            for (int c = 0; c < cols.size(); c++) {
                Object v = c < values.size() ? values.get(c) : null;
                PdfPCell cell = new PdfPCell(new Phrase(ReportFormat.cell(v, cols.get(c).kind(), true), TD));
                cell.setBorderColor(RULE);
                cell.setPadding(3.5f);
                if (r % 2 == 1) cell.setBackgroundColor(ZEBRA);
                cell.setHorizontalAlignment(numeric(cols.get(c).kind()) ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
                t.addCell(cell);
            }
            r++;
        }
        return t;
    }

    /** relative column widths from the longest text in each column: long text columns get room, number columns stay narrow */
    private static float[] widths(Section s) {
        List<Column> cols = s.columns();
        float[] w = new float[cols.size()];
        for (int c = 0; c < cols.size(); c++) {
            int longest = Math.min(cols.get(c).header().length(), 14);
            for (List<Object> values : s.rows()) {
                Object v = c < values.size() ? values.get(c) : null;
                longest = Math.max(longest, ReportFormat.cell(v, cols.get(c).kind(), true).length());
            }
            // bold header words must fit on one line (wrapping long headers between words is fine)
            int headerWord = 0;
            for (String word : cols.get(c).header().split(" ")) headerWord = Math.max(headerWord, word.length());
            float minimum = Math.max(5, headerWord * 1.2f + 1);
            w[c] = numeric(cols.get(c).kind()) ? Math.max(minimum, Math.min(longest, 14)) : Math.max(minimum, Math.min(longest, 48));
        }
        return w;
    }

    private static boolean numeric(Kind k) {
        return k == Kind.INT || k == Kind.DECIMAL || k == Kind.INR || k == Kind.PCT;
    }

    /** "SchoolHub · <title>" on the left, "Page n" on the right of every page */
    private static final class Footer extends PdfPageEventHelper {
        private final String title;

        Footer(String title) {
            this.title = title;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            float y = document.bottom() - 18;
            ColumnText.showTextAligned(cb, Element.ALIGN_LEFT, new Phrase("SchoolHub · " + title, NOTE), document.left(), y, 0);
            ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT, new Phrase("Page " + writer.getPageNumber(), NOTE), document.right(), y, 0);
        }
    }
}
