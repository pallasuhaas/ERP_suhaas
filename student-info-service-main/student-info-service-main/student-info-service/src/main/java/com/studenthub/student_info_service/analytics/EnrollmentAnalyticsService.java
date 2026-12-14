package com.studenthub.student_info_service.analytics;

import com.studenthub.student_info_service.analytics.EnrollmentAnalyticsResponse.*;
import com.studenthub.student_info_service.data.model.ClassCapacity;
import com.studenthub.student_info_service.data.model.ExitReason;
import com.studenthub.student_info_service.data.model.Student;
import com.studenthub.student_info_service.data.model.StudentStatus;
import com.studenthub.student_info_service.data.repository.ClassCapacityRepository;
import com.studenthub.student_info_service.data.repository.StudentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Read-only aggregation for the management portal's Enrollment Analytics. See EnrollmentAnalyticsResponse for definitions. */
@Service
public class EnrollmentAnalyticsService {

    static final double UNDERFILLED_BELOW_PCT = 60.0;
    private static final Pattern YEAR = Pattern.compile("(\\d{4})-(\\d{2})");

    private final StudentRepository studentRepository;
    private final ClassCapacityRepository capacityRepository;

    public EnrollmentAnalyticsService(StudentRepository studentRepository, ClassCapacityRepository capacityRepository) {
        this.studentRepository = studentRepository;
        this.capacityRepository = capacityRepository;
    }

    static String academicYearOf(LocalDate d) {
        int start = d.getMonthValue() >= 4 ? d.getYear() : d.getYear() - 1;
        return yearLabel(start);
    }

    private static String yearLabel(int start) {
        return start + "-" + String.format("%02d", (start + 1) % 100);
    }

    /** "2026-27" -> 2026; 400 for anything else, or for a year that has not started yet */
    static int parseYear(String year, LocalDate today) {
        Matcher m = YEAR.matcher(year.trim());
        if (!m.matches() || Integer.parseInt(m.group(2)) != (Integer.parseInt(m.group(1)) + 1) % 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "academicYear must look like 2026-27.");
        }
        int start = Integer.parseInt(m.group(1));
        if (LocalDate.of(start, 4, 1).isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Academic year " + year.trim() + " has not started yet.");
        }
        return start;
    }

    /** The day the student stopped being on the roll, or null if they are still on it. */
    static LocalDate leftOn(Student s) {
        if (s.getExitDate() != null) return s.getExitDate();
        if (s.getStatus() == StudentStatus.INACTIVE || s.getStatus() == StudentStatus.TRANSFERRED) {
            return s.getUpdatedAt() != null ? s.getUpdatedAt().toLocalDate() : LocalDate.now();
        }
        return null;
    }

    static boolean onRoll(Student s, LocalDate day) {
        if (s.getAdmissionDate() == null || s.getAdmissionDate().isAfter(day)) return false;
        LocalDate left = leftOn(s);
        return left == null || left.isAfter(day);
    }

    static String genderOf(Student s) {
        String g = s.getGender() == null ? "" : s.getGender().trim().toLowerCase(Locale.ROOT);
        if (g.equals("m") || g.startsWith("male") || g.startsWith("boy")) return "BOY";
        if (g.equals("f") || g.startsWith("female") || g.startsWith("girl")) return "GIRL";
        return "OTHER";
    }

    static int gradeKey(String g) {
        try { return Integer.parseInt(g.trim()); } catch (Exception e) { return Integer.MAX_VALUE; }
    }

    private static String grade(Student s) {
        return s.getGradeLevel() == null ? "?" : s.getGradeLevel().trim();
    }

    private static String section(Student s) {
        return s.getSection() == null || s.getSection().isBlank() ? "—" : s.getSection().trim().toUpperCase();
    }

    private static boolean within(LocalDate d, LocalDate from, LocalDate to) {
        return d != null && !d.isBefore(from) && !d.isAfter(to);
    }

    private static Double pct(long part, long whole) {
        return whole == 0 ? null : Math.round(part * 1000.0 / whole) / 10.0;
    }

    @Transactional(readOnly = true)
    public EnrollmentAnalyticsResponse analyse(String requestedYear, LocalDate today) {
        String year = requestedYear != null && !requestedYear.isBlank() ? requestedYear.trim() : academicYearOf(today);
        int startYear = parseYear(year, today);
        LocalDate from = LocalDate.of(startYear, 4, 1), to = LocalDate.of(startYear + 1, 3, 31);
        boolean complete = today.isAfter(to);
        LocalDate asOf = complete ? to : today;
        LocalDate prevFrom = from.minusYears(1), prevAsOf = asOf.minusYears(1);

        List<Student> students = studentRepository.findAll().stream()
                .filter(s -> s.getStatus() != StudentStatus.ARCHIVED).toList();
        List<ClassCapacity> capacities = capacityRepository.findAll();

        List<Student> roll = students.stream().filter(s -> onRoll(s, asOf)).toList();
        List<Student> admitted = students.stream().filter(s -> within(s.getAdmissionDate(), from, asOf)).toList();
        List<Student> leavers = students.stream().filter(s -> within(leftOn(s), from, asOf)).toList();
        long admissionsPrev = students.stream().filter(s -> within(s.getAdmissionDate(), prevFrom, prevAsOf)).count();
        long strengthYearAgo = students.stream().filter(s -> onRoll(s, prevAsOf)).count();
        List<Student> opening = students.stream().filter(s -> onRoll(s, from.minusDays(1))).toList();
        long retained = opening.stream().filter(s -> onRoll(s, asOf)).count();

        // ── months ──
        List<Month> months = new ArrayList<>();
        for (int k = 0; k < 12; k++) {
            YearMonth ym = YearMonth.of(startYear, 4).plusMonths(k);
            LocalDate mFrom = ym.atDay(1), mTo = ym.atEndOfMonth();
            boolean past = !mFrom.isAfter(asOf);
            boolean partial = past && mTo.isAfter(asOf);
            LocalDate end = partial ? asOf : mTo;
            long adm = past ? students.stream().filter(s -> within(s.getAdmissionDate(), mFrom, end)).count() : 0;
            long left = past ? students.stream().filter(s -> within(leftOn(s), mFrom, end)).count() : 0;
            long admPrev = students.stream().filter(s -> within(s.getAdmissionDate(), mFrom.minusYears(1), mTo.minusYears(1))).count();
            Long strengthAtEnd = past ? students.stream().filter(s -> onRoll(s, end)).count() : null;
            months.add(new Month(ym.toString(), ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + ym.getYear(),
                    past, partial, adm, admPrev, left, adm - left, strengthAtEnd));
        }

        // ── classes (grade + section) ──
        Map<String, ClassCapacity> capByClass = new HashMap<>();
        for (ClassCapacity c : capacities) capByClass.put(c.getGradeLevel().trim() + "|" + c.getSection().trim().toUpperCase(), c);
        Map<String, List<Student>> rollByClass = roll.stream()
                .collect(Collectors.groupingBy(s -> grade(s) + "|" + section(s), TreeMap::new, Collectors.toList()));
        Set<String> classKeys = new TreeSet<>(Comparator.comparing((String k) -> gradeKey(k.split("\\|")[0]))
                .thenComparing(k -> k.split("\\|")[0]).thenComparing(k -> k.split("\\|")[1]));
        classKeys.addAll(rollByClass.keySet());
        classKeys.addAll(capByClass.keySet());

        List<ClassRow> classes = new ArrayList<>();
        long totalCapacity = 0, seatedCapped = 0, full = 0, over = 0, under = 0, noCap = 0;
        for (String key : classKeys) {
            String[] parts = key.split("\\|");
            List<Student> in = rollByClass.getOrDefault(key, List.of());
            long boys = in.stream().filter(s -> genderOf(s).equals("BOY")).count();
            long girls = in.stream().filter(s -> genderOf(s).equals("GIRL")).count();
            ClassCapacity cap = capByClass.get(key);
            Integer capacity = cap == null ? null : cap.getCapacity();
            Double fill = capacity == null ? null : pct(in.size(), capacity);
            String flag;
            if (capacity == null) { flag = "NO_CAPACITY"; noCap++; }
            else {
                totalCapacity += capacity;
                seatedCapped += in.size();
                if (in.size() > capacity) { flag = "OVER"; over++; }
                else if (in.size() == capacity) { flag = "FULL"; full++; }
                else if (fill < UNDERFILLED_BELOW_PCT) { flag = "UNDER"; under++; }
                else flag = "OK";
            }
            classes.add(new ClassRow(parts[0], parts[1], boys, girls, in.size() - boys - girls, in.size(),
                    cap == null ? null : cap.getClassCapacityId(), capacity, fill, flag));
        }

        // ── grades ──
        Map<String, List<ClassRow>> classesByGrade = classes.stream()
                .collect(Collectors.groupingBy(ClassRow::gradeLevel, LinkedHashMap::new, Collectors.toList()));
        List<GradeRow> grades = new ArrayList<>();
        classesByGrade.forEach((g, rows) -> {
            List<ClassRow> capped = rows.stream().filter(r -> r.capacity() != null).toList();
            Integer capacity = capped.isEmpty() ? null : capped.stream().mapToInt(ClassRow::capacity).sum();
            Double fill = capacity == null ? null : pct(capped.stream().mapToLong(ClassRow::total).sum(), capacity);
            Predicate<Student> inGrade = s -> grade(s).equals(g);
            grades.add(new GradeRow(g, rows.stream().mapToLong(ClassRow::boys).sum(), rows.stream().mapToLong(ClassRow::girls).sum(),
                    rows.stream().mapToLong(ClassRow::other).sum(), rows.stream().mapToLong(ClassRow::total).sum(), capacity, fill,
                    admitted.stream().filter(inGrade).count(), leavers.stream().filter(inGrade).count()));
        });

        // ── leavers ──
        List<ReasonCount> byReason = Arrays.stream(ExitReason.values())
                .map(r -> new ReasonCount(r.name(), leavers.stream().filter(s -> reasonOf(s) == r).count()))
                .filter(r -> r.count() > 0)
                .sorted(Comparator.comparingLong(ReasonCount::count).reversed())
                .toList();
        List<GradeCount> byGrade = leavers.stream().collect(Collectors.groupingBy(EnrollmentAnalyticsService::grade, Collectors.counting()))
                .entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<String, Long> e) -> gradeKey(e.getKey())).thenComparing(Map.Entry::getKey))
                .map(e -> new GradeCount(e.getKey(), e.getValue())).toList();
        List<Leaver> leaverRows = leavers.stream()
                .sorted(Comparator.comparing(EnrollmentAnalyticsService::leftOn).reversed())
                .map(s -> new Leaver(s.getStudentId(), s.getFirstName() + " " + s.getLastName(), s.getAdmissionNumber(),
                        grade(s), section(s), genderOf(s), s.getAdmissionDate(), leftOn(s), reasonOf(s).name(),
                        s.getStatus().name(), s.getExitDate() == null))
                .toList();

        long boys = roll.stream().filter(s -> genderOf(s).equals("BOY")).count();
        long girls = roll.stream().filter(s -> genderOf(s).equals("GIRL")).count();
        Summary summary = new Summary(roll.size(), strengthYearAgo, roll.size() - strengthYearAgo, pct(roll.size() - strengthYearAgo, strengthYearAgo),
                admitted.size(), admissionsPrev, leavers.size(), opening.size(), retained, pct(retained, opening.size()),
                boys, girls, roll.size() - boys - girls, totalCapacity, seatedCapped, pct(seatedCapped, totalCapacity),
                noCap, full, over, under);

        List<String> notes = new ArrayList<>();
        notes.add("Classes use each student's current grade and section; grade history is not stored.");
        long estimated = leaverRows.stream().filter(Leaver::dateEstimated).count();
        if (estimated > 0) {
            notes.add(estimated + (estimated == 1 ? " leaver has" : " leavers have")
                    + " no recorded leaving date; the date their record was last changed is used.");
        }
        if (noCap > 0) {
            notes.add(noCap + (noCap == 1 ? " class has" : " classes have") + " no capacity set, so fill % leaves them out.");
        }

        return new EnrollmentAnalyticsResponse(year, yearLabel(startYear - 1), from, asOf, complete, summary, months,
                classes, grades, byReason, byGrade, leaverRows, notes);
    }

    private static ExitReason reasonOf(Student s) {
        if (s.getExitReason() != null) return s.getExitReason();
        return s.getStatus() == StudentStatus.TRANSFERRED ? ExitReason.TRANSFERRED : ExitReason.OTHER;
    }
}
