package com.studenthub.student_info_service.inquiry;

import com.studenthub.student_info_service.academicyear.AcademicYearRepository;
import com.studenthub.student_info_service.academicyear.AcademicYearService;
import com.studenthub.student_info_service.audit.AuditService;
import com.studenthub.student_info_service.data.model.Staff;
import com.studenthub.student_info_service.data.model.StaffStatus;
import com.studenthub.student_info_service.data.repository.StaffRepository;
import com.studenthub.student_info_service.data.repository.StudentRepository;
import com.studenthub.student_info_service.exception.ResourceNotFoundException;
import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Admission enquiries: the office pipeline and the public website form.
 * Status rules: ADMITTED only by linking a student (markAdmitted); LOST needs a reason; VISIT_SCHEDULED needs the
 * visit date; an ADMITTED enquiry is final. Logging a call / visit / email moves a NEW enquiry to CONTACTED.
 */
@Service
public class InquiryService {

    static final int DUPLICATE_DAYS = 60;
    static final long MIN_FILL_MILLIS = 3_000;

    public record View(Inquiry inquiry, String assignedStaffName, boolean overdue, List<InquiryActivity> activities) {}
    public record StatusRequest(InquiryStatus status, String note, String lostReason, LocalDate nextFollowUp) {}
    public record ActivityRequest(ActivityType type, String note, LocalDate nextFollowUp) {}
    public record AssignRequest(Long staffId) {}
    public record AdmittedRequest(Long studentId) {}
    public record PublicRequest(String parentName, String phone, String email, String childName, LocalDate childDob,
                                String gradeSought, String academicYear, String message, String website, Long startedAt) {}
    public record Prefill(Long inquiryId, String firstName, String lastName, LocalDate dateOfBirth, String gradeLevel,
                          String academicYear, String parentName, String parentPhone, String parentEmail) {}
    public record Summary(Map<InquiryStatus, Long> byStatus, long open, long dueToday, long overdue, long unassigned,
                          long newThisWeek, long admittedThisMonth) {}

    private final InquiryRepository repository;
    private final InquiryActivityRepository activities;
    private final StaffRepository staffRepository;
    private final StudentRepository studentRepository;
    private final AcademicYearRepository yearRepository;
    private final AcademicYearService years;
    private final AuditService audit;

    public InquiryService(InquiryRepository repository, InquiryActivityRepository activities, StaffRepository staffRepository,
                          StudentRepository studentRepository, AcademicYearRepository yearRepository, AcademicYearService years,
                          AuditService audit) {
        this.repository = repository;
        this.activities = activities;
        this.staffRepository = staffRepository;
        this.studentRepository = studentRepository;
        this.yearRepository = yearRepository;
        this.years = years;
        this.audit = audit;
    }

    // ── reading ──────────────────────────────────────────────────────────────

    /**
     * @param statuses  comma-separated, e.g. NEW,CONTACTED (blank = all)
     * @param assigned  a staff id, or "none" for unassigned
     * @param due       only open enquiries whose follow-up is today or earlier
     * @param sort      "followUp" (soonest first) or "created" (newest first, default)
     */
    @Transactional(readOnly = true)
    public Page<View> list(String statuses, InquirySource source, String grade, String assigned, boolean due, String q,
                           String sort, int page, int size) {
        Specification<Inquiry> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (statuses != null && !statuses.isBlank()) {
                List<InquiryStatus> st = Arrays.stream(statuses.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                        .map(s -> parseEnum(InquiryStatus.class, s, "status")).toList();
                p.add(root.get("status").in(st));
            }
            if (source != null) p.add(cb.equal(root.get("source"), source));
            if (grade != null && !grade.isBlank()) p.add(cb.equal(root.get("gradeSought"), grade.trim()));
            if ("none".equalsIgnoreCase(assigned)) p.add(cb.isNull(root.get("assignedStaffId")));
            else if (assigned != null && !assigned.isBlank()) p.add(cb.equal(root.get("assignedStaffId"), parseLong(assigned, "assigned")));
            if (due) {
                p.add(root.get("status").in(openStatuses()));
                p.add(cb.lessThanOrEqualTo(root.get("nextFollowUp"), LocalDate.now()));
            }
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase(Locale.ROOT).replace("%", "").replace("_", "") + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("parentName")), like), cb.like(cb.lower(root.get("childName")), like),
                        cb.like(root.get("phone"), like), cb.like(cb.lower(cb.coalesce(root.get("email"), "")), like)));
            }
            // soonest follow-up first, enquiries without one last (Hibernate criteria can't do NULLS LAST, so sort on a flag);
            // not for the count query that paging also runs
            boolean byFollowUp = "followUp".equalsIgnoreCase(sort);
            if (query.getResultType() != Long.class && query.getResultType() != long.class) {
                query.orderBy(byFollowUp
                        ? List.of(cb.asc(cb.selectCase().when(cb.isNull(root.get("nextFollowUp")), 1).otherwise(0)),
                                  cb.asc(root.get("nextFollowUp")), cb.desc(root.get("createdAt")), cb.desc(root.get("inquiryId")))
                        : List.of(cb.desc(root.get("createdAt")), cb.desc(root.get("inquiryId"))));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        Page<Inquiry> result = repository.findAll(spec, PageRequest.of(Math.max(0, page), Math.min(200, Math.max(1, size))));
        Map<Long, String> names = staffNames(result.getContent());
        return result.map(i -> view(i, names, false));
    }

    @Transactional(readOnly = true)
    public View get(Long id) {
        Inquiry i = find(id);
        return view(i, staffNames(List.of(i)), true);
    }

    @Transactional(readOnly = true)
    public Summary summary() {
        LocalDate today = LocalDate.now();
        List<Inquiry> all = repository.findAll();
        Map<InquiryStatus, Long> by = new EnumMap<>(InquiryStatus.class);
        for (InquiryStatus s : InquiryStatus.values()) by.put(s, 0L);
        all.forEach(i -> by.merge(i.getStatus(), 1L, Long::sum));
        List<Inquiry> open = all.stream().filter(i -> i.getStatus().isOpen()).toList();
        LocalDateTime weekAgo = today.minusDays(7).atStartOfDay();
        LocalDate monthStart = today.withDayOfMonth(1);
        return new Summary(by, open.size(),
                open.stream().filter(i -> today.equals(i.getNextFollowUp())).count(),
                open.stream().filter(i -> i.getNextFollowUp() != null && i.getNextFollowUp().isBefore(today)).count(),
                open.stream().filter(i -> i.getAssignedStaffId() == null).count(),
                all.stream().filter(i -> i.getCreatedAt().isAfter(weekAgo)).count(),
                all.stream().filter(i -> i.getStatus() == InquiryStatus.ADMITTED && i.getUpdatedAt() != null
                        && !i.getUpdatedAt().toLocalDate().isBefore(monthStart)).count());
    }

    // ── office actions ───────────────────────────────────────────────────────

    @Transactional
    public View create(Inquiry in) {
        in.setInquiryId(null);
        in.setStatus(InquiryStatus.NEW);
        in.setStudentId(null);
        in.setLostReason(null);
        if (in.getSource() == null) in.setSource(InquirySource.WALK_IN);
        prepare(in);
        if (in.getNextFollowUp() != null && in.getNextFollowUp().isBefore(LocalDate.now())) throw bad("The follow-up date can't be in the past.");
        if (in.getAssignedStaffId() != null) requireActiveStaff(in.getAssignedStaffId());
        Inquiry saved = save(in, "Enquiry received (" + label(in.getSource()) + ")");
        audit.record("inquiry.create", "Inquiry", saved.getInquiryId(), saved.getChildName() + " for grade " + saved.getGradeSought());
        return get(saved.getInquiryId());
    }

    @Transactional
    public View update(Long id, Inquiry changes) {
        Inquiry i = find(id);
        if (i.getStatus() == InquiryStatus.ADMITTED) throw conflict("This enquiry is already admitted, so its details are locked.");
        changes.setSource(changes.getSource() == null ? i.getSource() : changes.getSource());
        prepare(changes);
        i.setParentName(changes.getParentName());
        i.setPhone(changes.getPhone());
        i.setEmail(changes.getEmail());
        i.setChildName(changes.getChildName());
        i.setChildDob(changes.getChildDob());
        i.setGradeSought(changes.getGradeSought());
        i.setAcademicYear(changes.getAcademicYear());
        i.setSource(changes.getSource());
        i.setMessage(changes.getMessage());
        // status, assignment, follow-up and student link change only through their own actions
        repository.save(i);
        audit.record("inquiry.update", "Inquiry", id, i.getChildName());
        return get(id);
    }

    @Transactional
    public View changeStatus(Long id, StatusRequest req) {
        Inquiry i = find(id);
        if (req == null || req.status() == null) throw bad("Choose the new status.");
        InquiryStatus from = i.getStatus(), to = req.status();
        if (from == InquiryStatus.ADMITTED) throw conflict("This enquiry is already admitted.");
        if (to == InquiryStatus.ADMITTED) throw bad("Use \"Convert to admission\" to admit: it links the new student to this enquiry.");
        if (from == to) throw bad("The enquiry is already " + label(to) + ".");
        String note = trimNote(req.note());
        if (to == InquiryStatus.LOST) {
            if (req.lostReason() == null || req.lostReason().isBlank()) throw bad("Give a reason for marking the enquiry as lost.");
            i.setLostReason(req.lostReason().trim().length() > 200 ? req.lostReason().trim().substring(0, 200) : req.lostReason().trim());
            i.setNextFollowUp(null);
        } else {
            i.setLostReason(null);
            if (req.nextFollowUp() != null) i.setNextFollowUp(requireNotPast(req.nextFollowUp()));
            if (to == InquiryStatus.VISIT_SCHEDULED && req.nextFollowUp() == null) throw bad("Give the date of the visit.");
        }
        i.setStatus(to);
        i.setLastActivityAt(LocalDateTime.now());
        repository.save(i);
        String text = (from == InquiryStatus.LOST ? "Reopened: " : "") + label(from) + " → " + label(to)
                + (to == InquiryStatus.LOST ? " (" + i.getLostReason() + ")" : "")
                + (to == InquiryStatus.VISIT_SCHEDULED ? " on " + i.getNextFollowUp() : "") + (note == null ? "" : " · " + note);
        log(i, ActivityType.STATUS_CHANGE, text, from, to);
        audit.record("inquiry.status", "Inquiry", id, label(from) + " -> " + label(to));
        return get(id);
    }

    @Transactional
    public View addActivity(Long id, ActivityRequest req) {
        Inquiry i = find(id);
        if (req == null || req.type() == null) throw bad("Choose what happened (call, visit, email or note).");
        if (!EnumSet.of(ActivityType.CALL, ActivityType.VISIT, ActivityType.EMAIL, ActivityType.NOTE).contains(req.type())) {
            throw bad("Only calls, visits, emails and notes can be logged.");
        }
        String note = trimNote(req.note());
        if (req.type() == ActivityType.NOTE && note == null) throw bad("Write the note.");
        if (req.nextFollowUp() != null) {
            if (!i.getStatus().isOpen()) throw bad("A closed enquiry has no follow-up. Reopen it first.");
            i.setNextFollowUp(requireNotPast(req.nextFollowUp()));
        }
        i.setLastActivityAt(LocalDateTime.now());
        log(i, req.type(), note, null, null);
        if (i.getStatus() == InquiryStatus.NEW && req.type() != ActivityType.NOTE) {
            i.setStatus(InquiryStatus.CONTACTED);
            log(i, ActivityType.STATUS_CHANGE, "New → Contacted (after the first " + req.type().name().toLowerCase() + ")", InquiryStatus.NEW, InquiryStatus.CONTACTED);
        }
        repository.save(i);
        audit.record("inquiry.activity", "Inquiry", id, req.type().name());
        return get(id);
    }

    @Transactional
    public View assign(Long id, AssignRequest req) {
        Inquiry i = find(id);
        Long staffId = req == null ? null : req.staffId();
        String who = "nobody";
        if (staffId != null) {
            Staff s = requireActiveStaff(staffId);
            who = s.getFirstName() + " " + s.getLastName();
        }
        if (Objects.equals(i.getAssignedStaffId(), staffId)) return get(id);
        i.setAssignedStaffId(staffId);
        repository.save(i);
        log(i, ActivityType.ASSIGNED, "Assigned to " + who, null, null);
        audit.record("inquiry.assign", "Inquiry", id, "assigned to " + who);
        return get(id);
    }

    /** The details to start an admission with (the Add Student form, later the admission wizard). Changes nothing. */
    @Transactional(readOnly = true)
    public Prefill convert(Long id) {
        Inquiry i = find(id);
        if (i.getStatus() == InquiryStatus.ADMITTED) throw conflict("This enquiry is already admitted (student " + i.getStudentId() + ").");
        if (i.getStatus() == InquiryStatus.LOST) throw conflict("This enquiry is marked lost. Reopen it before admitting.");
        String[] parts = i.getChildName().split(" ", 2);
        return new Prefill(i.getInquiryId(), parts[0], parts.length > 1 ? parts[1] : "", i.getChildDob(), i.getGradeSought(),
                i.getAcademicYear(), i.getParentName(), i.getPhone(), i.getEmail());
    }

    /** Links the admitted student and closes the enquiry as ADMITTED. */
    @Transactional
    public View markAdmitted(Long id, AdmittedRequest req) {
        Inquiry i = find(id);
        if (req == null || req.studentId() == null) throw bad("studentId is required.");
        if (i.getStatus() == InquiryStatus.ADMITTED) throw conflict("This enquiry is already admitted.");
        if (!studentRepository.existsById(req.studentId())) throw new ResourceNotFoundException("Student not found with id: " + req.studentId());
        repository.findFirstByStudentId(req.studentId()).filter(o -> !o.getInquiryId().equals(id))
                .ifPresent(o -> { throw conflict("That student is already linked to enquiry #" + o.getInquiryId() + "."); });
        InquiryStatus from = i.getStatus();
        i.setStatus(InquiryStatus.ADMITTED);
        i.setStudentId(req.studentId());
        i.setNextFollowUp(null);
        i.setLostReason(null);
        i.setLastActivityAt(LocalDateTime.now());
        repository.save(i);
        log(i, ActivityType.STATUS_CHANGE, label(from) + " → Admitted (student " + req.studentId() + ")", from, InquiryStatus.ADMITTED);
        audit.record("inquiry.admitted", "Inquiry", id, "student " + req.studentId());
        return get(id);
    }

    @Transactional
    public void delete(Long id) {
        Inquiry i = find(id);
        activities.deleteByInquiryInquiryId(id);
        repository.delete(i);
        audit.record("inquiry.delete", "Inquiry", id, i.getChildName() + " (" + i.getPhone() + ")");
    }

    // ── public website form ──────────────────────────────────────────────────

    /**
     * @return true if saved; false if it looked automated (filled honeypot, or submitted faster than a person can)
     *         -- the caller answers both the same way so bots learn nothing.
     */
    @Transactional
    public boolean submitPublic(PublicRequest r) {
        if (r == null) throw bad("The enquiry form is empty.");
        if (r.website() != null && !r.website().isBlank()) return false;
        long now = System.currentTimeMillis();
        if (r.startedAt() == null || now - r.startedAt() < MIN_FILL_MILLIS || now - r.startedAt() > 86_400_000L) return false;
        Inquiry in = new Inquiry();
        in.setParentName(r.parentName());
        in.setPhone(r.phone());
        in.setEmail(r.email());
        in.setChildName(r.childName());
        in.setChildDob(r.childDob());
        in.setGradeSought(r.gradeSought());
        in.setAcademicYear(r.academicYear());
        in.setMessage(r.message());
        in.setSource(InquirySource.WEBSITE);
        in.setStatus(InquiryStatus.NEW);
        validatePublic(in);
        prepare(in);
        Inquiry saved = save(in, "Enquiry received from the website form");
        audit.record("inquiry.public-create", "Inquiry", saved.getInquiryId(), saved.getChildName() + " for grade " + saved.getGradeSought());
        return true;
    }

    /** Bean Validation by hand (the public request isn't the entity), with plain messages for parents. */
    private static void validatePublic(Inquiry in) {
        if (blank(in.getParentName()) || blank(in.getChildName())) throw bad("Please enter your name and your child's name.");
        if (in.getParentName().length() > 100 || in.getChildName().length() > 100) throw bad("Names can be at most 100 characters.");
        if (in.getPhone() == null || !in.getPhone().matches("\\d{10}")) throw bad("Please enter a 10-digit mobile number.");
        if (in.getEmail() != null && (in.getEmail().length() > 120 || !in.getEmail().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))) throw bad("Please check the email address.");
        if (in.getGradeSought() == null || !in.getGradeSought().matches("[1-9]|1[0-2]")) throw bad("Please choose the grade you are applying for.");
        if (in.getChildDob() != null && !in.getChildDob().isBefore(LocalDate.now())) throw bad("The date of birth must be in the past.");
        if (in.getMessage() != null && in.getMessage().length() > 1000) throw bad("The message can be at most 1000 characters.");
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private void prepare(Inquiry in) {
        if (in.getAcademicYear() == null || in.getAcademicYear().isBlank()) in.setAcademicYear(years.current().getYearLabel());
        in.setAcademicYear(in.getAcademicYear().trim());
        if (yearRepository.findByYearLabel(in.getAcademicYear()).isEmpty()) {
            throw bad("Academic year " + in.getAcademicYear() + " isn't set up. Add it in Finance → Academic Years.");
        }
        if (in.getChildDob() != null && in.getChildDob().isBefore(LocalDate.now().minusYears(25))) throw bad("Please check the date of birth.");
    }

    private Inquiry save(Inquiry in, String createdNote) {
        Inquiry saved = repository.save(in);
        String childKey = norm(saved.getChildName());
        repository.findByPhoneAndCreatedAtAfterOrderByCreatedAtAsc(saved.getPhone(), LocalDateTime.now().minusDays(DUPLICATE_DAYS)).stream()
                .filter(o -> !o.getInquiryId().equals(saved.getInquiryId()) && norm(o.getChildName()).equals(childKey))
                .findFirst().ifPresent(o -> { saved.setPossibleDuplicateOf(o.getInquiryId()); repository.save(saved); });
        log(saved, ActivityType.CREATED, createdNote, null, InquiryStatus.NEW);
        return saved;
    }

    private void log(Inquiry i, ActivityType type, String note, InquiryStatus from, InquiryStatus to) {
        activities.save(InquiryActivity.builder().inquiry(i).type(type).note(note).fromStatus(from).toStatus(to)
                .actor(actor()).at(LocalDateTime.now()).build());
    }

    private View view(Inquiry i, Map<Long, String> names, boolean withActivities) {
        boolean overdue = i.getStatus().isOpen() && i.getNextFollowUp() != null && i.getNextFollowUp().isBefore(LocalDate.now());
        return new View(i, i.getAssignedStaffId() == null ? null : names.get(i.getAssignedStaffId()), overdue,
                withActivities ? activities.findByInquiryInquiryIdOrderByAtDescActivityIdDesc(i.getInquiryId()) : List.of());
    }

    private Map<Long, String> staffNames(List<Inquiry> list) {
        Set<Long> ids = list.stream().map(Inquiry::getAssignedStaffId).filter(Objects::nonNull).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : staffRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Staff::getStaffId, s -> s.getFirstName() + " " + s.getLastName()));
    }

    private Staff requireActiveStaff(Long staffId) {
        Staff s = staffRepository.findById(staffId).orElseThrow(() -> bad("Staff member " + staffId + " doesn't exist."));
        if (s.getStatus() != StaffStatus.ACTIVE) throw bad(s.getFirstName() + " " + s.getLastName() + " has left, so enquiries can't be assigned to them.");
        return s;
    }

    private Inquiry find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Enquiry not found with id: " + id));
    }

    static List<InquiryStatus> openStatuses() {
        return Arrays.stream(InquiryStatus.values()).filter(InquiryStatus::isOpen).toList();
    }

    private static LocalDate requireNotPast(LocalDate d) {
        if (d.isBefore(LocalDate.now())) throw bad("The follow-up date can't be in the past.");
        if (d.isAfter(LocalDate.now().plusYears(1))) throw bad("The follow-up date must be within a year.");
        return d;
    }

    private static String trimNote(String note) {
        if (note == null || note.isBlank()) return null;
        String n = note.trim();
        if (n.length() > 1000) throw bad("The note can be at most 1000 characters.");
        return n;
    }

    static String label(Enum<?> e) {
        String s = e.name().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String actor() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a)) return "System";
        HttpServletRequest req = a.getRequest();
        if (req.getRequestURI().startsWith("/api/public/")) return "Website";
        String v = req.getHeader("X-Actor");
        if (v == null || v.isBlank()) return "Unknown";
        String s = v.replaceAll("[^A-Za-z0-9 ._-]", "").trim();
        return s.isEmpty() ? "Unknown" : s.length() > 60 ? s.substring(0, 60) : s;
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String v, String field) {
        try {
            return Enum.valueOf(type, v.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw bad("Invalid value '" + v + "' for '" + field + "'.");
        }
    }

    private static Long parseLong(String v, String field) {
        try {
            return Long.parseLong(v.trim());
        } catch (NumberFormatException e) {
            throw bad("Invalid value '" + v + "' for '" + field + "'.");
        }
    }

    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }

    private static ResponseStatusException conflict(String msg) {
        return new ResponseStatusException(HttpStatus.CONFLICT, msg);
    }

    static long daysBetween(LocalDateTime a, LocalDateTime b) {
        return ChronoUnit.DAYS.between(a.toLocalDate(), b.toLocalDate());
    }

    static <T> Map<String, Long> countBy(Collection<T> items, Function<T, String> key) {
        return items.stream().collect(Collectors.groupingBy(key, LinkedHashMap::new, Collectors.counting()));
    }
}
