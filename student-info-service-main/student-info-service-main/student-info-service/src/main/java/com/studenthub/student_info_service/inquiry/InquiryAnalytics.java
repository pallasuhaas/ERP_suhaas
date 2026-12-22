package com.studenthub.student_info_service.inquiry;

import com.studenthub.student_info_service.academicyear.AcademicYearService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Management analytics for admission enquiries of one academic year (the year the child is applying for).
 * Funnel = furthest stage each enquiry ever reached (from its status history), so a lost enquiry that had a visit
 * still counts at "Visit scheduled". Conversion = admitted / received.
 */
public final class InquiryAnalytics {

    private InquiryAnalytics() {}

    public record Summary(long received, long open, long admitted, long lost, Double conversionPct, Double avgDaysToAdmit,
                          long overdueFollowUps, long dueToday, long unassigned) {}
    public record Stage(String stage, String label, long count, Double pctOfReceived) {}
    public record SourceRow(String source, long received, long admitted, long lost, long open, Double conversionPct) {}
    public record Month(String month, String label, boolean past, long received, long admitted) {}
    public record NameCount(String name, long count) {}
    public record Response(String academicYear, LocalDate asOf, Summary summary, List<Stage> funnel, List<SourceRow> bySource,
                           List<Month> months, List<NameCount> lostReasons, List<NameCount> byGrade, List<String> notes) {}

    private static final List<InquiryStatus> ORDER = List.of(InquiryStatus.NEW, InquiryStatus.CONTACTED,
            InquiryStatus.VISIT_SCHEDULED, InquiryStatus.APPLIED, InquiryStatus.ADMITTED);

    @Service
    public static class Analyzer {
        private final InquiryRepository repository;
        private final InquiryActivityRepository activities;
        private final AcademicYearService years;
        private final com.studenthub.student_info_service.academicyear.AcademicYearRepository yearRepository;

        public Analyzer(InquiryRepository repository, InquiryActivityRepository activities, AcademicYearService years,
                        com.studenthub.student_info_service.academicyear.AcademicYearRepository yearRepository) {
            this.repository = repository;
            this.activities = activities;
            this.years = years;
            this.yearRepository = yearRepository;
        }

        /** Enquiries are mostly for years that haven't started, so any year that is set up is accepted. */
        public String requireYear(String year) {
            String y = year.trim();
            if (!y.matches("\\d{4}-\\d{2}")) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "academicYear must look like 2026-27.");
            if (yearRepository.findByYearLabel(y).isEmpty()) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Academic year " + y + " isn't set up.");
            return y;
        }

        @Transactional(readOnly = true)
        public Response analyse(String requestedYear, LocalDate today) {
            String year = requestedYear == null || requestedYear.isBlank() ? years.current().getYearLabel() : requestedYear.trim();
            List<Inquiry> list = repository.findAll().stream().filter(i -> year.equals(i.getAcademicYear())).toList();
            Set<Long> ids = list.stream().map(Inquiry::getInquiryId).collect(Collectors.toSet());
            Map<Long, List<InquiryActivity>> acts = activities.findAll().stream()
                    .filter(a -> ids.contains(a.getInquiry().getInquiryId()))
                    .collect(Collectors.groupingBy(a -> a.getInquiry().getInquiryId()));

            Map<Long, Integer> furthest = new HashMap<>();
            Map<Long, LocalDateTime> admittedAt = new HashMap<>();
            for (Inquiry i : list) {
                int f = rank(i.getStatus());
                for (InquiryActivity a : acts.getOrDefault(i.getInquiryId(), List.of())) {
                    if (a.getToStatus() != null) f = Math.max(f, rank(a.getToStatus()));
                    if (a.getToStatus() == InquiryStatus.ADMITTED) admittedAt.merge(i.getInquiryId(), a.getAt(), (x, y) -> x.isAfter(y) ? x : y);
                }
                furthest.put(i.getInquiryId(), f);
                if (i.getStatus() == InquiryStatus.ADMITTED) admittedAt.putIfAbsent(i.getInquiryId(), i.getUpdatedAt());
            }

            long received = list.size();
            long admitted = list.stream().filter(i -> i.getStatus() == InquiryStatus.ADMITTED).count();
            long lost = list.stream().filter(i -> i.getStatus() == InquiryStatus.LOST).count();
            List<Inquiry> open = list.stream().filter(i -> i.getStatus().isOpen()).toList();
            OptionalDouble avg = list.stream().filter(i -> admittedAt.containsKey(i.getInquiryId()))
                    .mapToLong(i -> ChronoUnit.DAYS.between(i.getCreatedAt().toLocalDate(), admittedAt.get(i.getInquiryId()).toLocalDate())).average();
            Summary summary = new Summary(received, open.size(), admitted, lost, pct(admitted, received),
                    avg.isPresent() ? Math.round(avg.getAsDouble() * 10) / 10.0 : null,
                    open.stream().filter(i -> i.getNextFollowUp() != null && i.getNextFollowUp().isBefore(today)).count(),
                    open.stream().filter(i -> today.equals(i.getNextFollowUp())).count(),
                    open.stream().filter(i -> i.getAssignedStaffId() == null).count());

            List<Stage> funnel = new ArrayList<>();
            for (int r = 0; r < ORDER.size(); r++) {
                final int rr = r;
                long n = r == ORDER.size() - 1 ? admitted : list.stream().filter(i -> furthest.get(i.getInquiryId()) >= rr).count();
                funnel.add(new Stage(ORDER.get(r).name(), r == 0 ? "Received" : InquiryService.label(ORDER.get(r)), n, pct(n, received)));
            }

            List<SourceRow> bySource = Arrays.stream(InquirySource.values()).map(s -> {
                List<Inquiry> in = list.stream().filter(i -> i.getSource() == s).toList();
                long a = in.stream().filter(i -> i.getStatus() == InquiryStatus.ADMITTED).count();
                long l = in.stream().filter(i -> i.getStatus() == InquiryStatus.LOST).count();
                return new SourceRow(s.name(), in.size(), a, l, in.size() - a - l, pct(a, in.size()));
            }).filter(r -> r.received() > 0).sorted(Comparator.comparingLong(SourceRow::received).reversed()).toList();

            int start = Integer.parseInt(year.substring(0, 4));
            List<Month> months = new ArrayList<>();
            // enquiries for a year usually start arriving months before it begins: show the 6 months before April too
            for (int k = -6; k < 12; k++) {
                YearMonth ym = YearMonth.of(start, 4).plusMonths(k);
                months.add(new Month(ym.toString(), ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + ym.getYear(),
                        !ym.atDay(1).isAfter(today),
                        list.stream().filter(i -> YearMonth.from(i.getCreatedAt()).equals(ym)).count(),
                        admittedAt.values().stream().filter(t -> YearMonth.from(t).equals(ym)).count()));
            }
            int first = 0, last = months.size() - 1;
            while (first < last && months.get(first).received() == 0 && months.get(first).admitted() == 0) first++;
            while (last > first && !months.get(last).past()) last--;
            months = months.subList(first, last + 1);

            List<NameCount> reasons = list.stream().filter(i -> i.getStatus() == InquiryStatus.LOST && i.getLostReason() != null)
                    .collect(Collectors.groupingBy(i -> i.getLostReason().trim(), Collectors.counting())).entrySet().stream()
                    .map(e -> new NameCount(e.getKey(), e.getValue())).sorted(Comparator.comparingLong(NameCount::count).reversed()).toList();
            List<NameCount> byGrade = list.stream().collect(Collectors.groupingBy(Inquiry::getGradeSought, Collectors.counting())).entrySet().stream()
                    .sorted(Comparator.comparingInt(e -> Integer.parseInt(e.getKey()))).map(e -> new NameCount(e.getKey(), e.getValue())).toList();

            List<String> notes = List.of("Enquiries are counted for the academic year the child is applying for.",
                    "The funnel counts the furthest step each enquiry reached, so a lost enquiry that had a visit still counts at \"Visit scheduled\".");
            return new Response(year, today, summary, funnel, bySource, months, reasons, byGrade, notes);
        }
    }

    @RestController
    public static class Controller {
        private final Analyzer analyzer;

        public Controller(Analyzer analyzer) {
            this.analyzer = analyzer;
        }

        /** Management: enquiry funnel and conversion by source for one academic year. Read-only. */
        @GetMapping("/api/analytics/inquiries")
        public Response get(@RequestParam(required = false) String academicYear,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
            String year = academicYear == null || academicYear.isBlank() ? null : analyzer.requireYear(academicYear);
            return analyzer.analyse(year, asOf != null ? asOf : LocalDate.now());
        }
    }

    static int rank(InquiryStatus s) {
        int i = ORDER.indexOf(s);
        return i < 0 ? 0 : i;
    }

    static Double pct(long part, long whole) {
        return whole == 0 ? null : Math.round(part * 1000.0 / whole) / 10.0;
    }
}
