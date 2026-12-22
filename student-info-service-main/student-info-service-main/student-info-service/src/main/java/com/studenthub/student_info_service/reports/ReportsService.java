package com.studenthub.student_info_service.reports;

import com.fasterxml.jackson.databind.JsonNode;
import com.studenthub.student_info_service.analytics.*;
import com.studenthub.student_info_service.client.AnalyticsClient;
import com.studenthub.student_info_service.data.model.Student;
import com.studenthub.student_info_service.data.repository.StudentRepository;
import com.studenthub.student_info_service.exception.ResourceNotFoundException;
import com.studenthub.student_info_service.reports.ReportModel.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static com.studenthub.student_info_service.reports.ReportModel.*;
import static com.studenthub.student_info_service.reports.ReportModel.Kind.*;

/**
 * The downloadable reports on the management Documents & Reports page. Each report is built once as a ReportModel
 * from the same data the analytics pages show, then rendered as Excel or PDF.
 */
@Service
public class ReportsService {

    public record ReportInfo(String key, String title, String description, String category, boolean usesAcademicYear) {}

    static final List<ReportInfo> CATALOGUE = List.of(
            new ReportInfo("fee-summary", "Fee Collection Summary", "Target, collected and outstanding; month-wise and by fee type; payment modes.", "Fees", true),
            new ReportInfo("fee-defaulters", "Defaulters & Overdue", "Students with overdue fees, how long and how much, with late and failed payments.", "Fees", true),
            new ReportInfo("discounts", "Discounts & Concessions", "Discounts by category and every discounted invoice.", "Fees", true),
            new ReportInfo("transport-costs", "Transport Running Costs", "Monthly running cost, cost per vehicle (fuel, litres, ₹/L) and by category.", "Transport", true),
            new ReportInfo("route-performance", "Route Performance", "Occupancy, on-time rate, missed pickups and running cost per route.", "Transport", true),
            new ReportInfo("incidents", "Incident Summary", "Incidents by type and route, and the full incident log.", "Transport", true),
            new ReportInfo("enrollment", "Enrollment & Class Strength", "Students on roll, class-wise strength and fill, admissions and leavers by month.", "Students", true),
            new ReportInfo("inquiries", "Admission Enquiries", "Enquiry funnel, conversion by source, lost reasons and every enquiry for the year.", "Students", true),
            new ReportInfo("staff", "Staff", "Headcount by department, joiners and leavers by month, and the staff directory.", "Staff", true),
            new ReportInfo("exceptions", "Exceptions", "Everything that currently needs attention, with the rule behind each check.", "Overview", false));

    private static final Map<String, String> FEE_TYPE = Map.of("TUITION", "Tuition", "TRANSPORT", "Transport", "LAB", "Lab", "REGISTRATION", "Registration",
            "BOOKS", "Books", "UNIFORM", "Uniform", "FOOD", "Food & Meals", "ANNUAL_DAY", "Annual Day", "OTHER", "Other");
    private static final Map<String, String> MODE = Map.of("UPI", "UPI", "CARD", "Card", "BANK_TRANSFER", "Net banking", "CASH", "Cash", "OTHER", "Other");
    private static final Map<String, String> DISCOUNT = Map.of("SIBLING", "Sibling discount", "MERIT", "Merit scholarship", "STAFF_CHILD", "Staff concession", "OTHER", "Need-based");
    private static final Map<String, String> COST = Map.of("FUEL", "Fuel", "MAINTENANCE", "Maintenance", "REPAIR", "Repairs", "TYRES", "Tyres", "INSURANCE", "Insurance", "OTHER", "Other");
    private static final Map<String, String> INCIDENT = Map.of("BREAKDOWN", "Breakdown", "ACCIDENT", "Accident", "DELAY", "Delay", "STUDENT_BEHAVIOUR", "Student behaviour", "MEDICAL", "Medical", "OTHER", "Other");
    private static final Map<String, String> STUDENT_EXIT = Map.of("TRANSFERRED", "Transferred to another school", "RELOCATED", "Family relocated", "FEE_ISSUES", "Fee issues", "ACADEMIC", "Academic", "OTHER", "Other");
    private static final Map<String, String> STAFF_EXIT = Map.of("RESIGNED", "Resigned", "RETIRED", "Retired", "CONTRACT_ENDED", "Contract ended", "TERMINATED", "Terminated", "OTHER", "Other");
    private static final Map<String, String> CLASS_FLAG = Map.of("OVER", "Over capacity", "FULL", "Full", "UNDER", "Under-filled", "OK", "OK", "NO_CAPACITY", "No capacity set");
    private static final Map<String, String> CATEGORY = Map.of("FEES", "Fees", "STUDENTS", "Students", "TRANSPORT", "Transport", "COMMUNICATION", "Communication", "ADMISSIONS", "Admissions");

    private final AnalyticsClient analytics;
    private final EnrollmentAnalyticsService enrollment;
    private final StaffAnalyticsService staff;
    private final ExceptionsService exceptions;
    private final StudentRepository studentRepository;
    private final com.studenthub.student_info_service.inquiry.InquiryAnalytics.Analyzer inquiryAnalytics;
    private final com.studenthub.student_info_service.inquiry.InquiryRepository inquiryRepository;

    public ReportsService(AnalyticsClient analytics, EnrollmentAnalyticsService enrollment, StaffAnalyticsService staff,
                          ExceptionsService exceptions, StudentRepository studentRepository,
                          com.studenthub.student_info_service.inquiry.InquiryAnalytics.Analyzer inquiryAnalytics,
                          com.studenthub.student_info_service.inquiry.InquiryRepository inquiryRepository) {
        this.inquiryAnalytics = inquiryAnalytics;
        this.inquiryRepository = inquiryRepository;
        this.analytics = analytics;
        this.enrollment = enrollment;
        this.staff = staff;
        this.exceptions = exceptions;
        this.studentRepository = studentRepository;
    }

    public List<ReportInfo> catalogue() {
        return CATALOGUE;
    }

    public ReportInfo info(String key) {
        return CATALOGUE.stream().filter(r -> r.key().equals(key)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("No report called '" + key + "'."));
    }

    /** @param year academic year such as 2026-27, already validated by the controller */
    @Transactional(readOnly = true)
    public ReportModel build(String key, String year) {
        ReportInfo info = info(key);
        return switch (key) {
            case "fee-summary" -> feeSummary(info, year);
            case "fee-defaulters" -> feeDefaulters(info, year);
            case "discounts" -> discounts(info, year);
            case "transport-costs" -> transportCosts(info, year);
            case "route-performance" -> routePerformance(info, year);
            case "incidents" -> incidents(info, year);
            case "enrollment" -> enrollmentReport(info, year);
            case "staff" -> staffReport(info, year);
            case "inquiries" -> inquiryReport(info, year);
            default -> exceptionsReport(info);
        };
    }

    // ── fees ────────────────────────────────────────────────────────────────

    private ReportModel feeSummary(ReportInfo info, String year) {
        JsonNode f = analytics.fee(year), s = f.path("summary");
        List<Kpi> kpis = List.of(
                kpi("Fee target", inr(s, "target")), kpi("Collected", inr(s, "collected")), kpi("Outstanding", inr(s, "outstanding")),
                kpi("Collected of fees due", pct(s, "collectionRatePct")),
                kpi("Overdue", inr(s, "overdueAmount") + " · " + s.path("overdueInvoices").asLong() + " invoices"),
                kpi("Projected by year end", inr(s, "projectedYearEnd")), kpi("Invoices", grouped(s, "invoiceCount")),
                kpi("Students invoiced", grouped(s, "studentCount")));
        Section months = new Section("Month-wise collection", List.of(text("Month"), col("Due", INR), col("Collected", INR), col("Outstanding", INR), text("Status")),
                rows(f.path("monthly"), m -> row(m.path("label").asText(), num(m, "expected"), num(m, "collected"), num(m, "outstanding"),
                        m.path("past").asBoolean() ? "Due" : "Upcoming")), "No invoices this year.");
        Section types = new Section("By fee type", List.of(text("Fee type"), col("Target", INR), col("Due so far", INR), col("Collected", INR), col("Outstanding", INR)),
                rows(f.path("categories"), c -> row(label(FEE_TYPE, c.path("feeType").asText()), num(c, "target"), num(c, "due"), num(c, "collected"), num(c, "outstanding"))),
                "No invoices this year.");
        Section modes = new Section("Payment modes", List.of(text("Mode"), col("Payments", INT), col("Amount", INR)),
                rows(f.path("modes"), m -> row(label(MODE, m.path("mode").asText()), num(m, "count"), num(m, "amount"))), "No payments recorded.");
        return model(info, year, f.path("asOf").asText(""), kpis, List.of(months, types, modes),
                List.of("Collected counts successful payments only; failed and pending payments are left out."));
    }

    private ReportModel feeDefaulters(ReportInfo info, String year) {
        JsonNode f = analytics.fee(year), s = f.path("summary");
        Map<Long, Student> students = studentIndex();
        List<JsonNode> list = list(f.path("defaulters")).stream().filter(d -> d.path("overdueAmount").asDouble() > 0).toList();
        List<Kpi> kpis = List.of(kpi("Overdue amount", inr(s, "overdueAmount")), kpi("Overdue invoices", grouped(s, "overdueInvoices")),
                kpi("Students with overdue fees", grouped(list.size())),
                kpi("Repeat defaulters", grouped(list.stream().filter(d -> d.path("repeat").asBoolean()).count())));
        Section rows = new Section("Students with overdue fees",
                List.of(text("Student"), text("Adm No."), text("Class"), col("Overdue since", DATE), col("Overdue amount", INR),
                        col("Overdue invoices", INT), col("Late payments", INT), col("Failed attempts", INT), text("Repeat defaulter")),
                list.stream().map(d -> {
                    Student st = students.get(d.path("studentId").asLong());
                    return row(name(st, d.path("studentId").asLong()), st == null ? "" : st.getAdmissionNumber(), classOf(st),
                            date(d, "overdueSince"), num(d, "overdueAmount"), num(d, "overdueInvoices"), num(d, "latePayments"),
                            num(d, "failedAttempts"), d.path("repeat").asBoolean() ? "Yes" : "");
                }).toList(), "No overdue fees.");
        return model(info, year, f.path("asOf").asText(""), kpis, List.of(rows), List.of("Overdue = past the due date and not fully paid."));
    }

    private ReportModel discounts(ReportInfo info, String year) {
        JsonNode f = analytics.fee(year), d = f.path("discounts");
        Map<Long, Student> students = studentIndex();
        List<Kpi> kpis = List.of(kpi("Total discounts", inr(d, "total")), kpi("Students", grouped(d, "students")),
                kpi("Share of gross fees", pct(d, "pctOfGross")), kpi("Top category", label(DISCOUNT, d.path("topCategory").asText("—"))));
        Section cats = new Section("By category", List.of(text("Category"), col("Students", INT), col("Amount", INR)),
                rows(d.path("byCategory"), c -> row(label(DISCOUNT, c.path("criteria").asText()), num(c, "students"), num(c, "amount"))), "No discounts this year.");
        Section rows = new Section("Discounted invoices",
                List.of(text("Student"), text("Adm No."), text("Class"), text("Fee type"), text("Policy"), col("Discount %", PCT), col("Amount", INR), col("Invoice", INT)),
                rows(d.path("rows"), r -> {
                    Student st = students.get(r.path("studentId").asLong());
                    return row(name(st, r.path("studentId").asLong()), st == null ? "" : st.getAdmissionNumber(), classOf(st),
                            label(FEE_TYPE, r.path("feeType").asText()), r.path("policyName").asText(), num(r, "percentage"), num(r, "amount"), num(r, "invoiceId"));
                }), "No discounted invoices.");
        return model(info, year, f.path("asOf").asText(""), kpis, List.of(cats, rows), List.of());
    }

    // ── transport ───────────────────────────────────────────────────────────

    private ReportModel transportCosts(ReportInfo info, String year) {
        JsonNode t = analytics.transport(year), s = t.path("summary");
        List<Kpi> kpis = List.of(kpi("Total running cost", inr(s, "totalOpex")), kpi("Fuel", inr(s, "fuelCost")),
                kpi("Average fuel per vehicle", s.path("avgFuelCostPerVehicle").isNull() ? "—" : inr(s, "avgFuelCostPerVehicle")),
                kpi("Cost per rider", s.path("costPerRider").isNull() ? "—" : inr(s, "costPerRider")),
                kpi("Month-on-month", s.path("momChangePct").isNull() ? "—" : (s.path("momChangePct").asDouble() > 0 ? "+" : "") + pct(s, "momChangePct")
                        + (s.path("momMonth").isNull() ? "" : " (" + s.path("momMonth").asText() + ")")),
                kpi("Highest cost route", s.path("highestCostRoute").asText("—")));
        Section months = new Section("Monthly running cost", List.of(text("Month"), col("Total", INR), col("Fuel", INR), col("Other", INR), col("Change vs previous month", PCT)),
                list(t.path("monthlyCost")).stream().filter(m -> m.path("past").asBoolean())
                        .map(m -> row(m.path("label").asText(), num(m, "total"), num(m, "fuel"), num(m, "other"), num(m, "changePct"))).toList(), "No costs recorded.");
        Section vehicles = new Section("By vehicle", List.of(text("Vehicle"), col("Total", INR), col("Fuel", INR), col("Litres", DECIMAL), col("Average ₹ per litre", DECIMAL)),
                rows(t.path("costByVehicle"), v -> row(v.path("registrationNumber").asText(), num(v, "total"), num(v, "fuel"), num(v, "litres"),
                        v.path("litres").asDouble() > 0 ? v.path("fuel").asDouble() / v.path("litres").asDouble() : null)), "No costs recorded.");
        Section cats = new Section("By category", List.of(text("Category"), col("Amount", INR), col("Entries", INT)),
                rows(t.path("costByCategory"), c -> row(label(COST, c.path("category").asText()), num(c, "amount"), num(c, "entries"))), "No costs recorded.");
        return model(info, year, t.path("asOf").asText(""), kpis, List.of(months, vehicles, cats), List.of());
    }

    private ReportModel routePerformance(ReportInfo info, String year) {
        JsonNode t = analytics.transport(year), s = t.path("summary");
        List<Kpi> kpis = List.of(kpi("Active routes", grouped(s, "activeRoutes")), kpi("Riders / seats", grouped(s, "riders") + " / " + grouped(s, "seats")),
                kpi("Average occupancy", s.path("occupancyPct").isNull() ? "—" : pct(s, "occupancyPct")),
                kpi("On-time rate", s.path("onTimePct").isNull() ? "—" : pct(s, "onTimePct")), kpi("Completed trips", grouped(s, "completedTrips")),
                kpi("Underperforming routes", grouped(s, "underperformingRoutes")));
        Section routes = new Section("Routes",
                List.of(text("Route"), text("Vehicle"), col("Riders", INT), col("Seats", INT), col("Occupancy", PCT), col("Completed trips", INT),
                        col("On time", PCT), col("Avg minutes", DECIMAL), col("Estimated minutes", INT), col("Missed pickups", INT), col("Running cost", INR),
                        col("Incidents", INT), text("Status")),
                rows(t.path("routes"), r -> row(r.path("routeName").asText(), r.path("vehicleReg").asText(""), num(r, "riders"), num(r, "capacity"),
                        num(r, "occupancyPct"), num(r, "completedTrips"), num(r, "onTimePct"), num(r, "avgDurationMin"), num(r, "estimatedMin"),
                        num(r, "missedPickups"), num(r, "opex"), num(r, "incidents"),
                        r.path("underperforming").asBoolean() ? "Underperforming: " + String.join("; ", texts(r.path("reasons"))) : "OK")), "No routes.");
        return model(info, year, t.path("asOf").asText(""), kpis, List.of(routes),
                List.of("On time = a completed trip within the route's estimated time + 10 minutes.",
                        "Underperforming = occupancy below 50% or on-time rate below 80% (with 5 or more trips)."));
    }

    private ReportModel incidents(ReportInfo info, String year) {
        JsonNode t = analytics.transport(year), i = t.path("incidents");
        List<Kpi> kpis = List.of(kpi("This academic year", grouped(i.path("rows").size())), kpi("Last 30 days", grouped(i, "last30Days")),
                kpi("High severity", grouped(i, "high")), kpi("Open now", grouped(i, "open")),
                kpi("Average time to resolve", i.path("avgHoursToResolve").isNull() ? "—" : ReportFormat.decimal(i.path("avgHoursToResolve").asDouble()) + " hours"));
        Section types = new Section("By type", List.of(text("Type"), col("Incidents", INT)),
                rows(i.path("byType"), x -> row(label(INCIDENT, x.path("name").asText()), num(x, "count"))), "No incidents.");
        Section routes = new Section("By route or vehicle", List.of(text("Route / vehicle"), col("Incidents", INT)),
                rows(i.path("byRoute"), x -> row(x.path("name").asText(), num(x, "count"))), "No incidents.");
        Section log = new Section("Incident log",
                List.of(col("When", DATETIME), text("Route"), text("Vehicle"), text("Type"), text("Severity"), text("Description"), text("Status"),
                        col("Resolved", DATETIME), col("Hours to resolve", DECIMAL)),
                rows(i.path("rows"), x -> row(dateTime(x, "occurredAt"), x.path("routeName").asText(""), x.path("vehicleReg").asText(""),
                        label(INCIDENT, x.path("type").asText()), x.path("severity").asText(), x.path("description").asText(""), x.path("status").asText(),
                        dateTime(x, "resolvedAt"), num(x, "hoursToResolve"))), "No incidents this year.");
        return model(info, year, t.path("asOf").asText(""), kpis, List.of(types, routes, log), List.of());
    }

    // ── students, staff, exceptions (this service) ──────────────────────────

    private ReportModel enrollmentReport(ReportInfo info, String year) {
        EnrollmentAnalyticsResponse e = enrollment.analyse(year, LocalDate.now());
        EnrollmentAnalyticsResponse.Summary s = e.summary();
        List<Kpi> kpis = List.of(kpi("Students on roll", grouped(s.strength())), kpi("A year earlier", grouped(s.strengthYearAgo())),
                kpi("New admissions", grouped(s.admissions())), kpi("Leavers", grouped(s.leavers())),
                kpi("Retention", s.retentionPct() == null ? "—" : ReportFormat.pct(s.retentionPct())),
                kpi("Seats filled", s.fillPct() == null ? "—" : ReportFormat.pct(s.fillPct()) + " of " + grouped(s.totalCapacity())),
                kpi("Boys : girls", grouped(s.boys()) + " : " + grouped(s.girls())),
                kpi("Full / over / under-filled classes", s.fullClasses() + " / " + s.overClasses() + " / " + s.underfilledClasses()));
        Section classes = new Section("Class-wise strength",
                List.of(text("Grade"), text("Section"), col("Boys", INT), col("Girls", INT), col("Other", INT), col("Total", INT), col("Capacity", INT), col("Fill", PCT), text("Status")),
                e.classes().stream().map(c -> row(c.gradeLevel(), c.section(), c.boys(), c.girls(), c.other(), c.total(), c.capacity(), c.fillPct(),
                        label(CLASS_FLAG, c.flag()))).toList(), "No classes.");
        Section months = new Section("Admissions and leavers by month",
                List.of(text("Month"), col("Admissions", INT), col("Admissions last year", INT), col("Leavers", INT), col("Net", INT), col("On roll at month end", INT)),
                e.months().stream().filter(EnrollmentAnalyticsResponse.Month::past)
                        .map(m -> row(m.label() + (m.partial() ? " (so far)" : ""), m.admissions(), m.admissionsPrevYear(), m.leavers(), m.net(), m.strengthAtEnd())).toList(),
                "No months yet.");
        Section leavers = new Section("Leavers",
                List.of(text("Adm No."), text("Name"), text("Grade"), text("Section"), col("Admitted", DATE), col("Left on", DATE), text("Reason"), text("Status")),
                e.leavers().stream().map(l -> row(l.admissionNumber(), l.name(), l.gradeLevel(), l.section(), l.admissionDate(), l.exitDate(),
                        label(STUDENT_EXIT, l.exitReason()), "TRANSFERRED".equals(l.status()) ? "Transferred" : "Left")).toList(), "No students left this year.");
        return model(info, year, e.asOf().toString(), kpis, List.of(classes, months, leavers), e.notes());
    }

    private ReportModel staffReport(ReportInfo info, String year) {
        StaffAnalyticsResponse a = staff.analyse(year, LocalDate.now());
        StaffAnalyticsResponse.Summary s = a.summary();
        List<Kpi> kpis = List.of(kpi("Staff headcount", grouped(s.headcount())), kpi("Teaching / non-teaching", s.teaching() + " / " + s.nonTeaching()),
                kpi("Students per teacher", s.studentsPerTeacher() == null ? "—" : ReportFormat.decimal(s.studentsPerTeacher()) + " : 1"),
                kpi("Joined", grouped(s.joined())), kpi("Left", grouped(s.left())),
                kpi("Attrition", s.attritionPct() == null ? "—" : ReportFormat.pct(s.attritionPct())),
                kpi("Average tenure", s.avgTenureYears() == null ? "—" : ReportFormat.decimal(s.avgTenureYears()) + " years"),
                kpi("Women : men", grouped(s.female()) + " : " + grouped(s.male())));
        Section depts = new Section("By department", List.of(text("Department"), col("Total", INT), col("Teaching", INT), col("Non-teaching", INT)),
                a.byDepartment().stream().map(g -> row(g.name(), g.total(), g.teaching(), g.nonTeaching())).toList(), "No staff on record.");
        Section months = new Section("Joined and left by month", List.of(text("Month"), col("Joined", INT), col("Left", INT), col("Headcount at month end", INT)),
                a.months().stream().filter(StaffAnalyticsResponse.Month::past)
                        .map(m -> row(m.label() + (m.partial() ? " (so far)" : ""), m.joined(), m.left(), m.headcountAtEnd())).toList(), "No months yet.");
        Section dir = new Section("Staff directory",
                List.of(text("Code"), text("Name"), text("Type"), text("Department"), text("Designation"), col("Joined", DATE), col("Left on", DATE),
                        text("Reason"), text("Status"), col("Tenure (years)", DECIMAL)),
                a.staff().stream().map(r -> row(r.employeeCode(), r.name(), "TEACHING".equals(r.staffType()) ? "Teaching" : "Non-teaching", r.department(),
                        r.designation(), r.joiningDate(), r.exitDate(), r.exitReason() == null ? "" : label(STAFF_EXIT, r.exitReason()),
                        "LEFT".equals(r.status()) ? "Left" : r.joinedThisYear() ? "Joined this year" : "On staff", r.tenureYears())).toList(), "No staff on record.");
        return model(info, year, a.asOf().toString(), kpis, List.of(depts, months, dir), a.notes());
    }

    private ReportModel inquiryReport(ReportInfo info, String year) {
        var a = inquiryAnalytics.analyse(year, LocalDate.now());
        var s = a.summary();
        List<Kpi> kpis = List.of(kpi("Enquiries received", grouped(s.received())), kpi("Admitted", grouped(s.admitted())),
                kpi("Conversion", s.conversionPct() == null ? "—" : ReportFormat.pct(s.conversionPct())), kpi("Still open", grouped(s.open())),
                kpi("Lost", grouped(s.lost())), kpi("Average days to admit", s.avgDaysToAdmit() == null ? "—" : ReportFormat.decimal(s.avgDaysToAdmit())),
                kpi("Follow-ups overdue", grouped(s.overdueFollowUps())), kpi("Unassigned", grouped(s.unassigned())));
        Section funnel = new Section("Funnel", List.of(text("Stage"), col("Enquiries", INT), col("Share of received", PCT)),
                a.funnel().stream().map(f -> row(f.label(), f.count(), f.pctOfReceived())).toList(), "No enquiries for this year.");
        Section sources = new Section("By source", List.of(text("Source"), col("Received", INT), col("Admitted", INT), col("Lost", INT), col("Open", INT), col("Conversion", PCT)),
                a.bySource().stream().map(r -> row(label(INQ_SOURCE, r.source()), r.received(), r.admitted(), r.lost(), r.open(), r.conversionPct())).toList(), "No enquiries for this year.");
        Section lost = new Section("Lost reasons", List.of(text("Reason"), col("Enquiries", INT)),
                a.lostReasons().stream().map(r -> row(r.name(), r.count())).toList(), "No enquiries were lost.");
        Section all = new Section("All enquiries", List.of(col("Received", DATE), text("Child"), text("Grade"), text("Parent"), text("Phone"), text("Source"),
                text("Status"), col("Next follow-up", DATE), text("Lost reason")),
                inquiryRepository.findAll().stream().filter(i -> year.equals(i.getAcademicYear()))
                        .sorted(Comparator.comparing(com.studenthub.student_info_service.inquiry.Inquiry::getCreatedAt).reversed())
                        .map(i -> row(i.getCreatedAt().toLocalDate(), i.getChildName(), i.getGradeSought(), i.getParentName(), i.getPhone(),
                                label(INQ_SOURCE, i.getSource().name()), label(INQ_STATUS, i.getStatus().name()), i.getNextFollowUp(), i.getLostReason())).toList(),
                "No enquiries for this year.");
        return model(info, year, a.asOf().toString(), kpis, List.of(funnel, sources, lost, all), a.notes());
    }

    private static final Map<String, String> INQ_SOURCE = Map.of("WEBSITE", "Website", "WALK_IN", "Walk-in", "PHONE", "Phone", "REFERRAL", "Referral", "SOCIAL", "Social media", "OTHER", "Other");
    private static final Map<String, String> INQ_STATUS = Map.of("NEW", "New", "CONTACTED", "Contacted", "VISIT_SCHEDULED", "Visit scheduled", "APPLIED", "Applied", "ADMITTED", "Admitted", "LOST", "Lost");

    private ReportModel exceptionsReport(ReportInfo info) {
        ExceptionsResponse x = exceptions.report(null);
        ExceptionsResponse.Summary s = x.summary();
        Map<String, String> checkLabel = x.checks().stream().collect(Collectors.toMap(ExceptionsResponse.Check::code, ExceptionsResponse.Check::label));
        List<Kpi> kpis = List.of(kpi("Needs attention", grouped(s.total())), kpi("High / medium / low", s.high() + " / " + s.medium() + " / " + s.low()),
                kpi("Overdue fees at risk", ReportFormat.inr(s.amountAtRisk(), false)), kpi("Students affected", grouped(s.studentsAffected())),
                kpi("Checks passing", s.checksPassing() + " of " + s.checks()), kpi("Checks not run", grouped(s.checksUnavailable())));
        Section checks = new Section("Checks",
                List.of(text("Category"), text("Check"), text("Rule"), col("Found", INT), col("High", INT), col("Medium", INT), col("Low", INT), col("Amount", INR), text("Checked")),
                x.checks().stream().map(c -> row(label(CATEGORY, c.category()), c.label(), c.description(), c.count(), c.high(), c.medium(), c.low(),
                        c.amount() == 0 ? null : c.amount(), c.available() ? "Yes" : "No (service down)")).toList(), "No checks.");
        Section items = new Section("Items",
                List.of(text("Severity"), text("Category"), text("Check"), text("Item"), text("Detail"), text("Student"), text("Adm No."), text("Class"),
                        col("Age (days)", INT), col("Amount", INR)),
                x.items().stream().map(i -> row(i.severity(), label(CATEGORY, i.category()), checkLabel.getOrDefault(i.code(), i.code()), i.title(), i.detail(),
                        i.studentName(), i.admissionNumber(), i.className(), i.ageDays(), i.amount())).toList(), "Nothing needs attention.");
        List<String> notes = new ArrayList<>(x.notes());
        x.sources().stream().filter(src -> !src.ok()).forEach(src -> notes.add(src.label() + " could not be checked: " + src.message() + "."));
        return new ReportModel(info.key(), info.title(), info.description(), "Snapshot as of " + x.asOf().format(ReportFormat.DATETIME),
                LocalDateTime.now(), kpis, List.of(checks, items), notes);
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private static ReportModel model(ReportInfo info, String year, String asOf, List<Kpi> kpis, List<Section> sections, List<String> notes) {
        String period = "Academic year " + year.replace("-", "–") + (asOf == null || asOf.isBlank() ? "" : " · figures as of " + LocalDate.parse(asOf.substring(0, 10)).format(ReportFormat.DATE));
        return new ReportModel(info.key(), info.title(), info.description(), period, LocalDateTime.now(), kpis, sections, notes);
    }

    private Map<Long, Student> studentIndex() {
        return studentRepository.findAll().stream().collect(Collectors.toMap(Student::getStudentId, s -> s));
    }

    private static String name(Student s, long id) {
        return s == null ? "Student #" + id : s.getFirstName() + " " + s.getLastName();
    }

    private static String classOf(Student s) {
        if (s == null) return "";
        return "Grade " + s.getGradeLevel() + (s.getSection() == null || s.getSection().isBlank() ? "" : "-" + s.getSection());
    }

    private static Kpi kpi(String label, String value) {
        return new Kpi(label, value);
    }

    private static List<JsonNode> list(JsonNode arr) {
        return arr == null || !arr.isArray() ? List.of() : StreamSupport.stream(arr.spliterator(), false).toList();
    }

    private static List<List<Object>> rows(JsonNode arr, Function<JsonNode, List<Object>> f) {
        return list(arr).stream().map(f).toList();
    }

    private static List<String> texts(JsonNode arr) {
        return list(arr).stream().map(JsonNode::asText).toList();
    }

    private static Number num(JsonNode n, String field) {
        JsonNode v = n.path(field);
        if (v.isMissingNode() || v.isNull()) return null;
        return v.isIntegralNumber() ? (Number) v.asLong() : (Number) v.asDouble();
    }

    private static LocalDate date(JsonNode n, String field) {
        String v = n.path(field).asText("");
        return v.isBlank() || "null".equals(v) ? null : LocalDate.parse(v.substring(0, 10));
    }

    private static LocalDateTime dateTime(JsonNode n, String field) {
        String v = n.path(field).asText("");
        return v.isBlank() || "null".equals(v) ? null : LocalDateTime.parse(v.length() > 19 ? v.substring(0, 19) : v);
    }

    private static String inr(JsonNode n, String field) {
        return ReportFormat.inr(n.path(field).asDouble(), false);
    }

    private static String pct(JsonNode n, String field) {
        return ReportFormat.pct(n.path(field).asDouble());
    }

    private static String grouped(JsonNode n, String field) {
        return ReportFormat.grouped(n.path(field).asDouble());
    }

    private static String grouped(long v) {
        return ReportFormat.grouped(v);
    }

    private static String label(Map<String, String> labels, String code) {
        return code == null ? "" : labels.getOrDefault(code, code);
    }
}
