package com.studenthub.student_info_service.reports;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

/** Downloadable reports (Excel / PDF) for the management Documents & Reports page. */
@RestController
@RequestMapping("/api/reports")
public class ReportsController {

    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ReportsService service;
    private final XlsxRenderer xlsx;
    private final PdfRenderer pdf;
    private final com.studenthub.student_info_service.academicyear.AcademicYearService years;
    private final com.studenthub.student_info_service.inquiry.InquiryAnalytics.Analyzer inquiries;

    public ReportsController(ReportsService service, XlsxRenderer xlsx, PdfRenderer pdf,
                             com.studenthub.student_info_service.academicyear.AcademicYearService years,
                             com.studenthub.student_info_service.inquiry.InquiryAnalytics.Analyzer inquiries) {
        this.inquiries = inquiries;
        this.service = service;
        this.xlsx = xlsx;
        this.pdf = pdf;
        this.years = years;
    }

    @GetMapping
    public List<ReportsService.ReportInfo> list() {
        return service.catalogue();
    }

    /**
     * @param format       xlsx or pdf
     * @param academicYear e.g. 2026-27; defaults to the current academic year (ignored by the Exceptions snapshot)
     */
    @GetMapping("/{key}")
    public ResponseEntity<byte[]> download(@PathVariable String key, @RequestParam(defaultValue = "xlsx") String format,
                                           @RequestParam(required = false) String academicYear) {
        ReportsService.ReportInfo info = service.info(key);
        String fmt = format.trim().toLowerCase();
        if (!fmt.equals("xlsx") && !fmt.equals("pdf")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "format must be xlsx or pdf.");
        }
        LocalDate today = LocalDate.now();
        String year = academicYear == null || academicYear.isBlank()
                ? years.current().getYearLabel()      // the year marked current in Settings (BUG-020b)
                : key.equals("inquiries") ? inquiries.requireYear(academicYear)   // enquiries are for years that haven't started
                : com.studenthub.student_info_service.analytics.AcademicYears.validate(academicYear, today);
        ReportModel model = service.build(key, year);
        byte[] body = fmt.equals("pdf") ? pdf.render(model) : xlsx.render(model);
        String file = key + "-" + (info.usesAcademicYear() ? year : today.toString()) + "." + fmt;
        return ResponseEntity.ok()
                .contentType(fmt.equals("pdf") ? MediaType.APPLICATION_PDF : XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file).build().toString())
                .body(body);
    }
}
