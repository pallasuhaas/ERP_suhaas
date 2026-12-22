package com.studenthub.student_info_service.analytics;

import com.studenthub.student_info_service.analytics.StaffAnalyticsResponse.*;
import com.studenthub.student_info_service.data.model.Staff;
import com.studenthub.student_info_service.data.model.StaffExitReason;
import com.studenthub.student_info_service.data.model.StaffType;
import com.studenthub.student_info_service.data.model.StudentStatus;
import com.studenthub.student_info_service.data.repository.StaffRepository;
import com.studenthub.student_info_service.data.repository.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Read-only aggregation for the management portal's Staff Analytics. See StaffAnalyticsResponse for definitions. */
@Service
public class StaffAnalyticsService {

    private final StaffRepository staffRepository;
    private final StudentRepository studentRepository;

    public StaffAnalyticsService(StaffRepository staffRepository, StudentRepository studentRepository) {
        this.staffRepository = staffRepository;
        this.studentRepository = studentRepository;
    }

    static boolean onStaff(Staff s, LocalDate day) {
        if (s.getJoiningDate() == null || s.getJoiningDate().isAfter(day)) return false;
        return s.getExitDate() == null || s.getExitDate().isAfter(day);
    }

    static String genderOf(String gender) {
        String g = gender == null ? "" : gender.trim().toLowerCase(Locale.ROOT);
        if (g.equals("m") || g.startsWith("male")) return "MALE";
        if (g.equals("f") || g.startsWith("female")) return "FEMALE";
        return "OTHER";
    }

    private static boolean within(LocalDate d, LocalDate from, LocalDate to) {
        return d != null && !d.isBefore(from) && !d.isAfter(to);
    }

    private static Double pct(long part, long whole) {
        return whole == 0 ? null : Math.round(part * 1000.0 / whole) / 10.0;
    }

    private static Double years(LocalDate from, LocalDate to) {
        return Math.round(ChronoUnit.DAYS.between(from, to) / 365.25 * 10) / 10.0;
    }

    @Transactional(readOnly = true)
    public StaffAnalyticsResponse analyse(String requestedYear, LocalDate today) {
        String year = requestedYear != null && !requestedYear.isBlank() ? requestedYear.trim() : EnrollmentAnalyticsService.academicYearOf(today);
        int startYear = EnrollmentAnalyticsService.parseYear(year, today);
        LocalDate from = LocalDate.of(startYear, 4, 1), to = LocalDate.of(startYear + 1, 3, 31);
        boolean complete = today.isAfter(to);
        LocalDate asOf = complete ? to : today;

        List<Staff> all = staffRepository.findAll();
        List<Staff> current = all.stream().filter(s -> onStaff(s, asOf)).toList();
        List<Staff> joined = all.stream().filter(s -> within(s.getJoiningDate(), from, asOf)).toList();
        List<Staff> left = all.stream().filter(s -> within(s.getExitDate(), from, asOf)).toList();
        long opening = all.stream().filter(s -> onStaff(s, from.minusDays(1))).count();
        long yearAgo = all.stream().filter(s -> onStaff(s, asOf.minusYears(1))).count();
        long teaching = current.stream().filter(s -> s.getStaffType() == StaffType.TEACHING).count();
        long students = studentRepository.findAll().stream()
                .filter(s -> s.getStatus() != StudentStatus.ARCHIVED && EnrollmentAnalyticsService.onRoll(s, asOf)).count();
        Double perTeacher = teaching == 0 ? null : Math.round(students * 10.0 / teaching) / 10.0;
        Double tenure = current.isEmpty() ? null
                : Math.round(current.stream().mapToDouble(s -> ChronoUnit.DAYS.between(s.getJoiningDate(), asOf) / 365.25).average().orElse(0) * 10) / 10.0;
        Map<String, Long> gender = current.stream().collect(Collectors.groupingBy(s -> genderOf(s.getGender()), Collectors.counting()));

        Summary summary = new Summary(current.size(), teaching, current.size() - teaching, yearAgo, students, perTeacher,
                joined.size(), left.size(), opening, pct(left.size(), opening), tenure,
                gender.getOrDefault("MALE", 0L), gender.getOrDefault("FEMALE", 0L), gender.getOrDefault("OTHER", 0L));

        // ── months ──
        List<Month> months = new ArrayList<>();
        for (int k = 0; k < 12; k++) {
            YearMonth ym = YearMonth.of(startYear, 4).plusMonths(k);
            LocalDate mFrom = ym.atDay(1), mTo = ym.atEndOfMonth();
            boolean past = !mFrom.isAfter(asOf);
            boolean partial = past && mTo.isAfter(asOf);
            LocalDate end = partial ? asOf : mTo;
            months.add(new Month(ym.toString(), ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + ym.getYear(), past, partial,
                    past ? all.stream().filter(s -> within(s.getJoiningDate(), mFrom, end)).count() : 0,
                    past ? all.stream().filter(s -> within(s.getExitDate(), mFrom, end)).count() : 0,
                    past ? all.stream().filter(s -> onStaff(s, end)).count() : null));
        }

        // ── groups ──
        Function<Function<Staff, String>, List<Group>> groupBy = key -> current.stream()
                .collect(Collectors.groupingBy(key, TreeMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(e -> {
                    long t = e.getValue().stream().filter(s -> s.getStaffType() == StaffType.TEACHING).count();
                    return new Group(e.getKey(), e.getValue().size(), t, e.getValue().size() - t);
                })
                .sorted(Comparator.comparingLong(Group::total).reversed().thenComparing(Group::name))
                .toList();
        List<Group> byDepartment = groupBy.apply(Staff::getDepartment);
        List<Group> byDesignation = groupBy.apply(Staff::getDesignation);

        List<ReasonCount> byReason = Arrays.stream(StaffExitReason.values())
                .map(r -> new ReasonCount(r.name(), left.stream().filter(s -> (s.getExitReason() == null ? StaffExitReason.OTHER : s.getExitReason()) == r).count()))
                .filter(r -> r.count() > 0)
                .sorted(Comparator.comparingLong(ReasonCount::count).reversed())
                .toList();

        // ── directory: current staff + this year's leavers ──
        LinkedHashMap<Long, Staff> rows = new LinkedHashMap<>();
        current.forEach(s -> rows.put(s.getStaffId(), s));
        left.forEach(s -> rows.putIfAbsent(s.getStaffId(), s));
        List<StaffRow> staff = rows.values().stream()
                .sorted(Comparator.comparing((Staff s) -> s.getStaffType().name()).thenComparing(Staff::getDepartment)
                        .thenComparing(Staff::getFirstName, String.CASE_INSENSITIVE_ORDER))
                .map(s -> new StaffRow(s.getStaffId(), s.getEmployeeCode(), s.getFirstName() + " " + s.getLastName(), s.getStaffType().name(),
                        s.getDepartment(), s.getDesignation(), genderOf(s.getGender()), s.getJoiningDate(), s.getExitDate(),
                        s.getExitReason() == null ? null : s.getExitReason().name(),
                        onStaff(s, asOf) ? "ACTIVE" : "LEFT",
                        years(s.getJoiningDate(), onStaff(s, asOf) ? asOf : s.getExitDate()),
                        within(s.getJoiningDate(), from, asOf), within(s.getExitDate(), from, asOf)))
                .toList();

        List<String> notes = new ArrayList<>();
        notes.add("Students per teacher counts every teacher on staff; class and subject assignments are not recorded yet.");
        if (teaching == 0) notes.add("No teaching staff on record for this date, so students per teacher can't be worked out.");

        return new StaffAnalyticsResponse(year, EnrollmentAnalyticsService.yearLabel(startYear - 1), from, asOf, complete, summary, months,
                byDepartment, byDesignation, byReason, staff, notes);
    }
}
