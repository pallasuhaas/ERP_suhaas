package com.studenthub.student_info_service.analytics;

import com.studenthub.student_info_service.analytics.ExceptionsResponse.*;
import com.studenthub.student_info_service.client.ServiceExceptionsClient;
import com.studenthub.student_info_service.client.ServiceExceptionsClient.RemoteItem;
import com.studenthub.student_info_service.client.ServiceExceptionsClient.Result;
import com.studenthub.student_info_service.data.model.ClassCapacity;
import com.studenthub.student_info_service.data.model.Guardian;
import com.studenthub.student_info_service.data.model.Student;
import com.studenthub.student_info_service.data.model.StudentStatus;
import com.studenthub.student_info_service.data.repository.ClassCapacityRepository;
import com.studenthub.student_info_service.data.repository.GuardianRepository;
import com.studenthub.student_info_service.data.repository.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Builds the management "Exceptions" report: this service's own student checks, the fee / transport /
 * communication reports of the other services, and checks that need data from two services
 * (e.g. a student who left but still rides the bus). If a service can't be read, its checks are marked
 * unavailable and the rest of the report still works.
 */
@Service
public class ExceptionsService {

    /** One rule. needs = the services whose data it reads (besides this one). */
    record Rule(String code, String category, String label, String description, List<String> needs) {}

    static final List<Rule> CHECKS = List.of(
            new Rule("FEE_OVERDUE", "FEES", "Overdue invoices",
                    "Past the due date and not fully paid (any year). High after 60 days, medium after 30.", List.of("payment")),
            new Rule("FEE_REPEAT_DEFAULTER", "FEES", "Repeat defaulters",
                    "Students with 2 or more overdue invoices. High with 3 or more.", List.of("payment")),
            new Rule("STU_NO_FEE", "FEES", "Students not invoiced this year",
                    "Active students with no fee invoice for the current academic year.", List.of("payment")),
            new Rule("FEE_LARGE_DISCOUNT", "FEES", "Large discounts",
                    "Invoices this year discounted by 40% or more of the fee. High at 75% or more.", List.of("payment")),
            new Rule("FEE_PAYMENT_FAILED", "FEES", "Failed payments",
                    "A payment failed in the last 14 days and the invoice is still unpaid.", List.of("payment")),
            new Rule("STU_LEFT_DUES", "FEES", "Leavers with unpaid dues",
                    "Students who left with money still unpaid on invoices already due.", List.of("payment")),
            new Rule("STU_LEFT_FUTURE_INVOICES", "FEES", "Leavers with future invoices",
                    "Students who left but still have unpaid invoices due later. Cancel or waive them.", List.of("payment")),
            new Rule("STU_NO_GUARDIAN_PHONE", "STUDENTS", "No parent phone",
                    "Active students with no parent/guardian phone number, so the parent can't log in or get alerts.", List.of()),
            new Rule("STU_NO_SECTION", "STUDENTS", "No section",
                    "Active students with no section assigned.", List.of()),
            new Rule("STU_CLASS_OVER_CAPACITY", "STUDENTS", "Classes over capacity",
                    "Classes with more active students than the capacity set by the admin.", List.of()),
            new Rule("TR_OVER_CAPACITY", "TRANSPORT", "Vehicles over capacity",
                    "More students assigned to a vehicle than it has seats.", List.of("transport")),
            new Rule("TR_VEHICLE_INACTIVE", "TRANSPORT", "Inactive vehicles in use",
                    "Vehicles marked INACTIVE that still have students assigned.", List.of("transport")),
            new Rule("TR_NO_DRIVER", "TRANSPORT", "Vehicles without a driver",
                    "Vehicles with students assigned but no driver, or an inactive driver.", List.of("transport")),
            new Rule("TR_ROUTE_NO_VEHICLE", "TRANSPORT", "Routes without a vehicle",
                    "Routes with no vehicle. High when students are assigned to the route.", List.of("transport")),
            new Rule("TR_INCIDENT_OPEN", "TRANSPORT", "Incidents left open",
                    "High-severity incidents open for more than 24 hours, or any incident open more than 7 days.", List.of("transport")),
            new Rule("STU_LEFT_TRANSPORT", "TRANSPORT", "Leavers still on transport",
                    "Students who left but still have an active transport assignment.", List.of("transport")),
            new Rule("INQ_FOLLOWUP_OVERDUE", "ADMISSIONS", "Enquiry follow-ups overdue",
                    "Open admission enquiries whose follow-up date has passed. High after 7 days.", List.of()),
            new Rule("INQ_UNASSIGNED", "ADMISSIONS", "Enquiries nobody owns",
                    "Open enquiries older than 2 days with no staff member assigned. Medium after 7 days.", List.of()),
            new Rule("TICKET_STALE", "COMMUNICATION", "Tickets waiting",
                    "Open or in-progress support tickets with no activity for more than 3 days. High after 7 days.", List.of("notification")),
            new Rule("CHAT_UNANSWERED", "COMMUNICATION", "Unread parent messages",
                    "Chat threads with a parent message unread by the school for more than 24 hours. High after 72 hours.", List.of("notification")));

    private static final Map<String, Rule> BY_CODE = CHECKS.stream().collect(Collectors.toMap(Rule::code, r -> r));
    private static final Map<String, String> SOURCE_LABEL = Map.of("student", "Students", "payment", "Fees (payment-service)",
            "transport", "Transport (transport-service)", "notification", "Communication (notification-service)");
    private static final Map<String, Integer> SEVERITY_RANK = Map.of("HIGH", 0, "MEDIUM", 1, "LOW", 2);

    private final StudentRepository studentRepository;
    private final GuardianRepository guardianRepository;
    private final ClassCapacityRepository capacityRepository;
    private final com.studenthub.student_info_service.inquiry.InquiryRepository inquiryRepository;
    private final ServiceExceptionsClient client;

    public ExceptionsService(StudentRepository studentRepository, GuardianRepository guardianRepository,
                             ClassCapacityRepository capacityRepository, ServiceExceptionsClient client,
                             com.studenthub.student_info_service.inquiry.InquiryRepository inquiryRepository) {
        this.studentRepository = studentRepository;
        this.guardianRepository = guardianRepository;
        this.capacityRepository = capacityRepository;
        this.client = client;
        this.inquiryRepository = inquiryRepository;
    }

    private static boolean left(Student s) {
        return s.getStatus() == StudentStatus.INACTIVE || s.getStatus() == StudentStatus.TRANSFERRED;
    }

    private static String classOf(Student s) {
        return "Grade " + (s.getGradeLevel() == null ? "?" : s.getGradeLevel().trim())
                + (s.getSection() == null || s.getSection().isBlank() ? "" : "-" + s.getSection().trim().toUpperCase());
    }

    private static long toLong(Object o) {
        return o instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(o));
    }

    private static double toDouble(Object o) {
        return o instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(o));
    }

    @Transactional(readOnly = true)
    public ExceptionsResponse report(LocalDateTime asOfParam) {
        LocalDateTime now = asOfParam != null ? asOfParam : LocalDateTime.now();
        LocalDate today = now.toLocalDate();

        Map<String, Result> remote = new LinkedHashMap<>();
        for (String src : List.of("payment", "transport", "notification")) remote.put(src, client.fetch(src, asOfParam));

        List<Student> students = studentRepository.findAll();
        Map<Long, Student> byId = students.stream().collect(Collectors.toMap(Student::getStudentId, s -> s));
        List<Student> active = students.stream().filter(s -> s.getStatus() == StudentStatus.ACTIVE).toList();
        List<Student> leavers = students.stream().filter(ExceptionsService::left).toList();

        List<RemoteItem> raw = new ArrayList<>();
        remote.values().stream().filter(Result::ok).forEach(r -> raw.addAll(r.report().items() == null ? List.of() : r.report().items()));

        // ── admissions: enquiry follow-ups overdue, enquiries nobody owns ──
        for (var inq : inquiryRepository.findAll()) {
            if (!inq.getStatus().isOpen()) continue;
            String who = inq.getChildName() + " (grade " + inq.getGradeSought() + ", " + inq.getParentName() + ", " + inq.getPhone() + ")";
            if (inq.getNextFollowUp() != null && inq.getNextFollowUp().isBefore(today)) {
                long late = ChronoUnit.DAYS.between(inq.getNextFollowUp(), today);
                raw.add(new RemoteItem("INQ_FOLLOWUP_OVERDUE", late > 7 ? "HIGH" : "MEDIUM",
                        "Follow-up " + late + (late == 1 ? " day" : " days") + " overdue", who + " · " + inq.getStatus().name().replace('_', ' ').toLowerCase(),
                        null, "INQUIRY", inq.getInquiryId(), null, late, inq.getNextFollowUp()));
            }
            long age = ChronoUnit.DAYS.between(inq.getCreatedAt().toLocalDate(), today);
            if (inq.getAssignedStaffId() == null && age > 2) {
                raw.add(new RemoteItem("INQ_UNASSIGNED", age > 7 ? "MEDIUM" : "LOW", "Enquiry unassigned for " + age + " days",
                        who + " · assign it to someone in Admin → Inquiries", null, "INQUIRY", inq.getInquiryId(), null, age, inq.getCreatedAt().toLocalDate()));
            }
        }

        // ── students: no parent phone, no section, class over capacity ──
        Set<Long> withPhone = guardianRepository.findAll().stream()
                .filter(g -> g.getStudent() != null && g.getPhone() != null && !g.getPhone().isBlank())
                .map(g -> g.getStudent().getStudentId()).collect(Collectors.toSet());
        for (Student s : active) {
            if (!withPhone.contains(s.getStudentId())) {
                raw.add(new RemoteItem("STU_NO_GUARDIAN_PHONE", "MEDIUM", "No parent phone number",
                        "Add a guardian with a phone so the parent can log in and receive alerts",
                        s.getStudentId(), "STUDENT", s.getStudentId(), null, null, null));
            }
            if (s.getSection() == null || s.getSection().isBlank()) {
                raw.add(new RemoteItem("STU_NO_SECTION", "LOW", "No section assigned", "Grade " + s.getGradeLevel() + " · assign a section",
                        s.getStudentId(), "STUDENT", s.getStudentId(), null, null, null));
            }
        }
        Map<String, Long> roll = active.stream().filter(s -> s.getSection() != null && !s.getSection().isBlank())
                .collect(Collectors.groupingBy(s -> s.getGradeLevel().trim() + "|" + s.getSection().trim().toUpperCase(), Collectors.counting()));
        for (ClassCapacity c : capacityRepository.findAll()) {
            long n = roll.getOrDefault(c.getGradeLevel().trim() + "|" + c.getSection().trim().toUpperCase(), 0L);
            if (n > c.getCapacity()) {
                raw.add(new RemoteItem("STU_CLASS_OVER_CAPACITY", "MEDIUM",
                        "Grade " + c.getGradeLevel() + "-" + c.getSection() + " has " + n + " students for " + c.getCapacity() + " seats",
                        (n - c.getCapacity()) + " over capacity · raise the capacity or move students",
                        null, "CLASS", c.getClassCapacityId(), null, null, null));
            }
        }

        // ── checks that need fee data ──
        Result pay = remote.get("payment");
        if (pay.ok() && pay.report().facts() != null) {
            Map<String, Object> f = pay.report().facts();
            String year = String.valueOf(f.getOrDefault("academicYear", ""));
            Set<Long> invoiced = ((Collection<?>) f.getOrDefault("invoicedThisYear", List.of())).stream()
                    .map(ExceptionsService::toLong).collect(Collectors.toSet());
            Map<?, ?> dues = (Map<?, ?>) f.getOrDefault("dueOutstanding", Map.of());
            Map<?, ?> future = (Map<?, ?>) f.getOrDefault("futureUnpaid", Map.of());
            for (Student s : active) {
                if (s.getAdmissionDate() != null && !s.getAdmissionDate().isAfter(today) && !invoiced.contains(s.getStudentId())) {
                    raw.add(new RemoteItem("STU_NO_FEE", "HIGH", "Not invoiced for " + year,
                            "Admitted " + s.getAdmissionDate() + " · no fee invoice this academic year",
                            s.getStudentId(), "STUDENT", s.getStudentId(), null,
                            ChronoUnit.DAYS.between(s.getAdmissionDate(), today), s.getAdmissionDate()));
                }
            }
            for (Student s : leavers) {
                Object due = dues.get(String.valueOf(s.getStudentId()));
                if (due != null && toDouble(due) > 0.005) {
                    raw.add(new RemoteItem("STU_LEFT_DUES", "MEDIUM", "Left with " + inr(toDouble(due)) + " unpaid",
                            "Left on " + s.getExitDate() + " · collect or write off the dues",
                            s.getStudentId(), "STUDENT", s.getStudentId(), toDouble(due), daysSince(s.getExitDate(), today), s.getExitDate()));
                }
                Object n = future.get(String.valueOf(s.getStudentId()));
                if (n != null && toLong(n) > 0) {
                    raw.add(new RemoteItem("STU_LEFT_FUTURE_INVOICES", "LOW",
                            toLong(n) + " unpaid " + (toLong(n) == 1 ? "invoice" : "invoices") + " due after leaving",
                            "Left on " + s.getExitDate() + " · cancel or waive future invoices",
                            s.getStudentId(), "STUDENT", s.getStudentId(), null, daysSince(s.getExitDate(), today), s.getExitDate()));
                }
            }
        }

        // ── checks that need transport data ──
        Result tr = remote.get("transport");
        if (tr.ok() && tr.report().facts() != null) {
            Map<?, ?> riders = (Map<?, ?>) tr.report().facts().getOrDefault("activeRiders", Map.of());
            for (Student s : leavers) {
                Object route = riders.get(String.valueOf(s.getStudentId()));
                if (route != null) {
                    raw.add(new RemoteItem("STU_LEFT_TRANSPORT", "MEDIUM", "Left but still assigned to transport",
                            "Left on " + s.getExitDate() + " · still on " + route + " · end the assignment to free the seat",
                            s.getStudentId(), "STUDENT", s.getStudentId(), null, daysSince(s.getExitDate(), today), s.getExitDate()));
                }
            }
        }

        // ── enrich, drop archived students, sort ──
        List<Item> items = new ArrayList<>();
        long orphans = 0;
        for (RemoteItem r : raw) {
            Rule rule = BY_CODE.get(r.code());
            if (rule == null) continue;                                   // unknown check from a newer service version
            Student s = r.studentId() == null ? null : byId.get(r.studentId());
            if (s != null && s.getStatus() == StudentStatus.ARCHIVED) continue;
            if (r.studentId() != null && s == null) { orphans++; continue; }   // record of a student that no longer exists
            String name = s == null ? null : s.getFirstName() + " " + s.getLastName();
            items.add(new Item(r.code() + "-" + r.entityType() + "-" + r.entityId(), r.code(), rule.category(), r.severity(), r.title(), r.detail(),
                    r.studentId(), name, s == null ? null : s.getAdmissionNumber(), s == null ? null : classOf(s),
                    s == null ? null : s.getStatus().name(), r.entityType(), r.entityId(), r.amount(), r.ageDays(), r.since()));
        }
        items.sort(Comparator.comparing((Item i) -> SEVERITY_RANK.getOrDefault(i.severity(), 3))
                .thenComparing(i -> i.ageDays() == null ? 0 : -i.ageDays())
                .thenComparing(i -> i.amount() == null ? 0 : -i.amount())
                .thenComparing(Item::id));

        // ── sources, checks, summary ──
        List<Source> sources = new ArrayList<>();
        sources.add(new Source("student", SOURCE_LABEL.get("student"), true, null));
        remote.forEach((k, r) -> sources.add(new Source(k, SOURCE_LABEL.get(k), r.ok(), r.error())));
        Set<String> down = remote.entrySet().stream().filter(e -> !e.getValue().ok()).map(Map.Entry::getKey).collect(Collectors.toSet());

        Map<String, List<Item>> byCode = items.stream().collect(Collectors.groupingBy(Item::code));
        List<Check> checks = CHECKS.stream().map(rule -> {
            List<Item> list = byCode.getOrDefault(rule.code(), List.of());
            boolean available = rule.needs().stream().noneMatch(down::contains);
            return new Check(rule.code(), rule.category(), rule.label(), rule.description(), available, list.size(),
                    count(list, "HIGH"), count(list, "MEDIUM"), count(list, "LOW"),
                    Math.round(list.stream().mapToDouble(i -> i.amount() == null ? 0 : i.amount()).sum() * 100) / 100.0);
        }).toList();

        double atRisk = items.stream().filter(i -> i.code().equals("FEE_OVERDUE")).mapToDouble(i -> i.amount() == null ? 0 : i.amount()).sum();
        Summary summary = new Summary(items.size(), count(items, "HIGH"), count(items, "MEDIUM"), count(items, "LOW"),
                Math.round(atRisk * 100) / 100.0, items.stream().map(Item::studentId).filter(Objects::nonNull).distinct().count(),
                checks.size(), checks.stream().filter(c -> c.available() && c.count() == 0).count(),
                checks.stream().filter(c -> !c.available()).count());
        List<String> notes = new ArrayList<>();
        notes.add("Archived students are left out.");
        if (orphans > 0) {
            notes.add(orphans + (orphans == 1 ? " item belongs" : " items belong")
                    + " to students who no longer exist in the student records (deleted), so " + (orphans == 1 ? "it is" : "they are") + " not listed.");
        }
        if (!down.isEmpty()) {
            notes.add("Some checks could not run because a service did not respond: "
                    + down.stream().map(SOURCE_LABEL::get).sorted().collect(Collectors.joining(", ")) + ".");
        }
        return new ExceptionsResponse(now, summary, sources, checks, items, notes);
    }

    private static long count(List<Item> list, String severity) {
        return list.stream().filter(i -> severity.equals(i.severity())).count();
    }

    private static Long daysSince(LocalDate d, LocalDate today) {
        return d == null ? null : ChronoUnit.DAYS.between(d, today);
    }

    /** ₹2,85,300 (Indian digit grouping) for amounts inside item text */
    static String inr(double amount) {
        long n = Math.round(Math.abs(amount));
        String s = Long.toString(n);
        if (s.length() > 3) {
            StringBuilder head = new StringBuilder(s.substring(0, s.length() - 3));
            for (int i = head.length() - 2; i > 0; i -= 2) head.insert(i, ',');
            s = head + "," + s.substring(s.length() - 3);
        }
        return (amount < 0 && n != 0 ? "-" : "") + "₹" + s;
    }
}
