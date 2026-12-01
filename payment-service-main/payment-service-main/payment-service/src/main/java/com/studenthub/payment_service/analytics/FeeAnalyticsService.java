package com.studenthub.payment_service.analytics;

import com.studenthub.payment_service.analytics.FeeAnalyticsResponse.*;
import com.studenthub.payment_service.data.model.*;
import com.studenthub.payment_service.data.repository.FeeInvoiceRepository;
import com.studenthub.payment_service.data.repository.PaymentTransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Management / Super Admin fee analytics. Read-only aggregation over invoices and payments of one academic
 * year (an invoice belongs to the year of its fee structure, e.g. "2026-27" = April 2026 to March 2027).
 */
@Service
public class FeeAnalyticsService {

    private final FeeInvoiceRepository invoiceRepository;
    private final PaymentTransactionRepository transactionRepository;

    public FeeAnalyticsService(FeeInvoiceRepository invoiceRepository, PaymentTransactionRepository transactionRepository) {
        this.invoiceRepository = invoiceRepository;
        this.transactionRepository = transactionRepository;
    }

    /** "2026-27" for any date from April 2026 to March 2027. */
    static String academicYearOf(LocalDate d) {
        int start = d.getMonthValue() >= 4 ? d.getYear() : d.getYear() - 1;
        return start + "-" + String.format("%02d", (start + 1) % 100);
    }

    @Transactional(readOnly = true)
    public FeeAnalyticsResponse analyse(String requestedYear, LocalDate asOf) {
        List<FeeInvoice> all = invoiceRepository.findAll();
        List<String> years = all.stream()
                .map(i -> i.getFeeStructure().getAcademicYear())
                .filter(Objects::nonNull).distinct().sorted(Comparator.reverseOrder()).toList();
        String year = requestedYear != null && !requestedYear.isBlank() ? requestedYear
                : years.contains(academicYearOf(asOf)) ? academicYearOf(asOf)
                : years.isEmpty() ? academicYearOf(asOf) : years.get(0);

        List<FeeInvoice> invoices = all.stream().filter(i -> year.equals(i.getFeeStructure().getAcademicYear())).toList();
        Set<Long> invoiceIds = invoices.stream().map(FeeInvoice::getInvoiceId).collect(Collectors.toSet());
        Map<Long, List<PaymentTransaction>> txByInvoice = transactionRepository.findAll().stream()
                .filter(t -> invoiceIds.contains(t.getInvoice().getInvoiceId()))
                .collect(Collectors.groupingBy(t -> t.getInvoice().getInvoiceId()));
        Function<FeeInvoice, List<PaymentTransaction>> txOf = i -> txByInvoice.getOrDefault(i.getInvoiceId(), List.of());
        Function<FeeInvoice, List<PaymentTransaction>> paidTx = i -> txOf.apply(i).stream()
                .filter(t -> t.getStatus() == PaymentStatus.SUCCESS).toList();

        // collected per invoice
        Map<Long, Double> collected = new HashMap<>();
        for (FeeInvoice i : invoices) {
            double total = nz(i.getTotalAmount());
            double paid = paidTx.apply(i).stream().mapToDouble(t -> nz(t.getAmountPaid())).sum();
            collected.put(i.getInvoiceId(), i.getStatus() == InvoiceStatus.PAID ? total : Math.min(total, paid));
        }
        Function<FeeInvoice, Double> col = i -> collected.get(i.getInvoiceId());
        java.util.function.Predicate<FeeInvoice> isDue = i -> i.getDueDate() != null && !i.getDueDate().isAfter(asOf);
        java.util.function.Predicate<FeeInvoice> isOverdue = i -> i.getDueDate() != null && i.getDueDate().isBefore(asOf)
                && i.getStatus() != InvoiceStatus.PAID && col.apply(i) < nz(i.getTotalAmount()) - 0.005;

        // ── summary ──
        double gross = sum(invoices, i -> nz(i.getFeeStructure().getAmount()));
        double discount = sum(invoices, i -> nz(i.getDiscountApplied()));
        double target = sum(invoices, i -> nz(i.getTotalAmount()));
        double collectedTotal = sum(invoices, col);
        List<FeeInvoice> due = invoices.stream().filter(isDue).toList();
        double dueToDate = sum(due, i -> nz(i.getTotalAmount()));
        double collectedOnDue = sum(due, col);
        double rate = dueToDate > 0 ? collectedOnDue / dueToDate : 0;
        YearMonth thisMonth = YearMonth.from(asOf);
        double expectedThisMonth = sum(invoices.stream().filter(i -> i.getDueDate() != null
                && YearMonth.from(i.getDueDate()).equals(thisMonth)).toList(), i -> nz(i.getTotalAmount()));
        double collectedThisMonth = invoices.stream().flatMap(i -> paidTx.apply(i).stream())
                .filter(t -> t.getPaymentDate() != null && YearMonth.from(t.getPaymentDate()).equals(thisMonth))
                .mapToDouble(t -> nz(t.getAmountPaid())).sum();
        double projected = collectedTotal + (target - collectedTotal) * (dueToDate > 0 ? rate : 1);
        List<FeeInvoice> overdue = invoices.stream().filter(isOverdue).toList();
        double overdueAmount = sum(overdue, i -> nz(i.getTotalAmount()) - col.apply(i));
        Summary summary = new Summary(r(gross), r(discount), r(target), r(collectedTotal), r(target - collectedTotal),
                r(dueToDate), r(collectedOnDue), r(rate * 100), r(expectedThisMonth), r(collectedThisMonth), r(projected),
                r(overdueAmount), overdue.size(), invoices.size(),
                invoices.stream().map(FeeInvoice::getStudentId).distinct().count());

        // ── monthly (Apr..Mar of the academic year, by due month) ──
        int startYear = Integer.parseInt(year.substring(0, 4));
        List<YearMonth> months = new ArrayList<>();
        for (int k = 0; k < 12; k++) months.add(YearMonth.of(startYear, 4).plusMonths(k));
        Map<YearMonth, List<FeeInvoice>> byDueMonth = invoices.stream().filter(i -> i.getDueDate() != null)
                .collect(Collectors.groupingBy(i -> YearMonth.from(i.getDueDate())));
        List<MonthRow> monthly = months.stream().map(m -> {
            List<FeeInvoice> list = byDueMonth.getOrDefault(m, List.of());
            double exp = sum(list, i -> nz(i.getTotalAmount())), got = sum(list, col);
            return new MonthRow(m.toString(), label(m), r(exp), r(got), r(exp - got), !m.isAfter(thisMonth));
        }).toList();

        // ── categories ──
        Map<String, List<FeeInvoice>> byType = invoices.stream()
                .collect(Collectors.groupingBy(i -> String.valueOf(i.getFeeStructure().getFeeType()), TreeMap::new, Collectors.toList()));
        List<CategoryRow> categories = byType.entrySet().stream().map(e -> {
            List<FeeInvoice> list = e.getValue();
            List<FeeInvoice> dueList = list.stream().filter(isDue).toList();
            double t = sum(list, i -> nz(i.getTotalAmount())), c = sum(list, col);
            double d = sum(dueList, i -> nz(i.getTotalAmount())), cd = sum(dueList, col);
            return new CategoryRow(e.getKey(), r(t), r(d), r(c), r(t - c), r(cd - d));
        }).sorted(Comparator.comparingDouble(CategoryRow::target).reversed()).toList();

        // ── forecast detail (month x category) ──
        List<ForecastRow> forecastRows = new ArrayList<>();
        for (YearMonth m : months) {
            Map<String, List<FeeInvoice>> cat = byDueMonth.getOrDefault(m, List.of()).stream()
                    .collect(Collectors.groupingBy(i -> String.valueOf(i.getFeeStructure().getFeeType()), TreeMap::new, Collectors.toList()));
            for (var e : cat.entrySet()) {
                double exp = sum(e.getValue(), i -> nz(i.getTotalAmount())), got = sum(e.getValue(), col);
                boolean past = !m.isAfter(thisMonth);
                forecastRows.add(new ForecastRow(m.toString(), label(m), e.getKey(), r(exp), r(got), r(got - exp),
                        past && exp > 0 ? r(got / exp * 100) : null));
            }
        }

        // ── payment timing, modes, late trend (SUCCESS payments) ──
        long early = 0, onTime = 0, late = 0;
        Map<String, long[]> modeCount = new TreeMap<>();
        Map<String, double[]> modeAmount = new TreeMap<>();
        Map<YearMonth, Long> lateByMonth = new HashMap<>();
        for (FeeInvoice i : invoices) {
            for (PaymentTransaction t : paidTx.apply(i)) {
                long days = daysFromDue(i, t);
                if (days <= -7) early++; else if (days <= 0) onTime++; else {
                    late++;
                    if (t.getPaymentDate() != null) lateByMonth.merge(YearMonth.from(t.getPaymentDate()), 1L, Long::sum);
                }
                String mode = String.valueOf(t.getPaymentMode());
                modeCount.computeIfAbsent(mode, k -> new long[1])[0]++;
                modeAmount.computeIfAbsent(mode, k -> new double[1])[0] += nz(t.getAmountPaid());
            }
        }
        long paidWithoutRecord = invoices.stream().filter(i -> i.getStatus() == InvoiceStatus.PAID && paidTx.apply(i).isEmpty()).count();
        Timing timing = new Timing(early, onTime, late, paidWithoutRecord);
        List<ModeRow> modes = modeCount.keySet().stream()
                .map(m -> new ModeRow(m, modeCount.get(m)[0], r(modeAmount.get(m)[0])))
                .sorted(Comparator.comparingLong(ModeRow::count).reversed()).toList();
        List<LateRow> lateTrend = months.stream().map(m -> new LateRow(m.toString(), label(m), lateByMonth.getOrDefault(m, 0L))).toList();

        // ── per student: defaulters + behaviour ──
        Map<Long, List<FeeInvoice>> byStudent = invoices.stream().collect(Collectors.groupingBy(FeeInvoice::getStudentId));
        List<DefaulterRow> defaulters = new ArrayList<>();
        List<BehaviourRow> behaviour = new ArrayList<>();
        for (var e : byStudent.entrySet()) {
            List<FeeInvoice> list = e.getValue();
            List<FeeInvoice> od = list.stream().filter(isOverdue).toList();
            List<long[]> pays = new ArrayList<>(); // [daysFromDue]
            Map<String, Long> modeUse = new HashMap<>();
            long failed = 0;
            for (FeeInvoice i : list) {
                for (PaymentTransaction t : txOf.apply(i)) {
                    if (t.getStatus() == PaymentStatus.FAILURE) { failed++; continue; }
                    if (t.getStatus() != PaymentStatus.SUCCESS) continue;
                    pays.add(new long[]{daysFromDue(i, t)});
                    modeUse.merge(String.valueOf(t.getPaymentMode()), 1L, Long::sum);
                }
            }
            long latePays = pays.stream().filter(p -> p[0] > 0).count();
            if (!od.isEmpty()) {
                defaulters.add(new DefaulterRow(e.getKey(),
                        od.stream().map(FeeInvoice::getDueDate).min(Comparator.naturalOrder()).orElse(null),
                        r(sum(od, i -> nz(i.getTotalAmount()) - col.apply(i))), od.size(), latePays, failed,
                        od.size() >= 2 || latePays >= 2));
            }
            if (!pays.isEmpty()) {
                double avg = pays.stream().mapToLong(p -> p[0]).average().orElse(0);
                String top = modeUse.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("—");
                String tag = !od.isEmpty() ? "Overdue" : avg <= -7 ? "Early" : avg <= 0 ? "On time" : "Late";
                behaviour.add(new BehaviourRow(e.getKey(), pays.size(), r(avg), top, tag));
            }
        }
        defaulters.sort(Comparator.comparingDouble(DefaulterRow::overdueAmount).reversed());
        behaviour.sort(Comparator.comparingDouble(BehaviourRow::avgDaysFromDue).reversed());

        // ── discounts ──
        List<FeeInvoice> discounted = invoices.stream().filter(i -> i.getDiscountPolicy() != null && nz(i.getDiscountApplied()) > 0).toList();
        Map<String, List<FeeInvoice>> byCriteria = discounted.stream()
                .collect(Collectors.groupingBy(i -> String.valueOf(i.getDiscountPolicy().getCriteria())));
        List<DiscountCategoryRow> byCategory = byCriteria.entrySet().stream()
                .map(e -> new DiscountCategoryRow(e.getKey(), e.getValue().stream().map(FeeInvoice::getStudentId).distinct().count(),
                        r(sum(e.getValue(), i -> nz(i.getDiscountApplied())))))
                .sorted(Comparator.comparingDouble(DiscountCategoryRow::amount).reversed()).toList();
        List<DiscountRow> discountRows = discounted.stream()
                .map(i -> new DiscountRow(i.getStudentId(), i.getInvoiceId(), String.valueOf(i.getFeeStructure().getFeeType()),
                        i.getDiscountPolicy().getName(), String.valueOf(i.getDiscountPolicy().getCriteria()),
                        nz(i.getDiscountPolicy().getDiscountPercentage()), r(nz(i.getDiscountApplied()))))
                .sorted(Comparator.comparingDouble(DiscountRow::amount).reversed()).toList();
        double discountTotal = sum(discounted, i -> nz(i.getDiscountApplied()));
        Discounts discounts = new Discounts(r(discountTotal), discounted.stream().map(FeeInvoice::getStudentId).distinct().count(),
                gross > 0 ? r(discountTotal / gross * 100) : 0, byCategory.isEmpty() ? null : byCategory.get(0).criteria(),
                byCategory, discountRows);

        return new FeeAnalyticsResponse(year, years.isEmpty() ? List.of(year) : years, asOf, summary, monthly, categories,
                forecastRows, timing, modes, lateTrend, defaulters, behaviour, discounts);
    }

    private static long daysFromDue(FeeInvoice i, PaymentTransaction t) {
        if (i.getDueDate() == null || t.getPaymentDate() == null) return 0;
        return ChronoUnit.DAYS.between(i.getDueDate(), t.getPaymentDate());
    }

    private static String label(YearMonth m) {
        return m.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + String.valueOf(m.getYear()).substring(2);
    }

    private static double sum(List<FeeInvoice> list, Function<FeeInvoice, Double> f) {
        return list.stream().mapToDouble(f::apply).sum();
    }

    private static double nz(Double d) { return d == null ? 0 : d; }

    private static double r(double d) { return Math.round(d * 100) / 100.0; }
}
