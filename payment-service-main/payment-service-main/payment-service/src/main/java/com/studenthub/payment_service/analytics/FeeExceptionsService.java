package com.studenthub.payment_service.analytics;

import com.studenthub.payment_service.data.model.*;
import com.studenthub.payment_service.data.repository.FeeInvoiceRepository;
import com.studenthub.payment_service.data.repository.PaymentTransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Management "Exceptions": fee problems that need someone's attention. Uses the same "collected" and "overdue"
 * definitions as {@link FeeAnalyticsService}, so the two pages always agree.
 *
 *  FEE_OVERDUE          an invoice past its due date and not fully paid (all years). HIGH > 60 days, MEDIUM > 30, else LOW
 *  FEE_REPEAT_DEFAULTER a student with 2+ overdue invoices. HIGH with 3+, else MEDIUM
 *  FEE_LARGE_DISCOUNT   an invoice this academic year discounted by 40%+ of the fee. HIGH at 75%+, else MEDIUM
 *  FEE_PAYMENT_FAILED   a failed payment in the last 14 days on an invoice that is still not paid. LOW
 *
 * facts (used by the student-service for cross-service checks):
 *  invoicedThisYear     student ids with at least one invoice in the current academic year
 *  dueOutstanding       per student: unpaid amount on invoices already due
 *  futureUnpaid         per student: number of unpaid invoices due after asOf
 */
@Service
public class FeeExceptionsService {

    static final double LARGE_DISCOUNT_PCT = 40.0;
    static final int FAILED_PAYMENT_DAYS = 14;

    private final FeeInvoiceRepository invoiceRepository;
    private final PaymentTransactionRepository transactionRepository;

    public FeeExceptionsService(FeeInvoiceRepository invoiceRepository, PaymentTransactionRepository transactionRepository) {
        this.invoiceRepository = invoiceRepository;
        this.transactionRepository = transactionRepository;
    }

    private static double nz(Double d) { return d == null ? 0 : d; }
    private static double r(double d) { return Math.round(d * 100) / 100.0; }

    @Transactional(readOnly = true)
    public ServiceExceptions find(LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        String year = FeeAnalyticsService.academicYearOf(today);
        List<FeeInvoice> invoices = invoiceRepository.findAll();
        Map<Long, List<PaymentTransaction>> txByInvoice = transactionRepository.findAll().stream()
                .filter(t -> t.getInvoice() != null)
                .collect(Collectors.groupingBy(t -> t.getInvoice().getInvoiceId()));

        Map<Long, Double> collected = new HashMap<>();
        for (FeeInvoice i : invoices) {
            double total = nz(i.getTotalAmount());
            double paid = txByInvoice.getOrDefault(i.getInvoiceId(), List.of()).stream()
                    .filter(t -> t.getStatus() == PaymentStatus.SUCCESS).mapToDouble(t -> nz(t.getAmountPaid())).sum();
            collected.put(i.getInvoiceId(), i.getStatus() == InvoiceStatus.PAID ? total : Math.min(total, paid));
        }
        java.util.function.ToDoubleFunction<FeeInvoice> unpaid = i -> Math.max(0, nz(i.getTotalAmount()) - collected.get(i.getInvoiceId()));
        java.util.function.Predicate<FeeInvoice> open = i -> i.getStatus() != InvoiceStatus.PAID && unpaid.applyAsDouble(i) > 0.005;
        java.util.function.Predicate<FeeInvoice> overdue = i -> i.getDueDate() != null && i.getDueDate().isBefore(today) && open.test(i);

        List<ExceptionItem> items = new ArrayList<>();

        // ── overdue invoices ──
        Map<Long, List<FeeInvoice>> overdueByStudent = new TreeMap<>();
        for (FeeInvoice i : invoices) {
            if (!overdue.test(i)) continue;
            long days = ChronoUnit.DAYS.between(i.getDueDate(), today);
            String sev = days > 60 ? "HIGH" : days > 30 ? "MEDIUM" : "LOW";
            FeeStructure fs = i.getFeeStructure();
            items.add(new ExceptionItem("FEE_OVERDUE", sev,
                    "Invoice #" + i.getInvoiceId() + " overdue by " + days + (days == 1 ? " day" : " days"),
                    label(fs) + " · due " + i.getDueDate() + " · " + inr(unpaid.applyAsDouble(i)) + " unpaid of " + inr(nz(i.getTotalAmount())),
                    i.getStudentId(), "INVOICE", i.getInvoiceId(), r(unpaid.applyAsDouble(i)), days, i.getDueDate()));
            overdueByStudent.computeIfAbsent(i.getStudentId(), k -> new ArrayList<>()).add(i);
        }

        // ── repeat defaulters ──
        overdueByStudent.forEach((studentId, list) -> {
            if (list.size() < 2) return;
            double amount = list.stream().mapToDouble(unpaid).sum();
            LocalDate oldest = list.stream().map(FeeInvoice::getDueDate).min(Comparator.naturalOrder()).orElse(today);
            items.add(new ExceptionItem("FEE_REPEAT_DEFAULTER", list.size() >= 3 ? "HIGH" : "MEDIUM",
                    list.size() + " overdue invoices",
                    inr(amount) + " overdue in total · oldest due " + oldest,
                    studentId, "STUDENT", studentId, r(amount), ChronoUnit.DAYS.between(oldest, today), oldest));
        });

        // ── large discounts (this academic year) ──
        for (FeeInvoice i : invoices) {
            FeeStructure fs = i.getFeeStructure();
            if (fs == null || !year.equals(fs.getAcademicYear()) || nz(fs.getAmount()) <= 0) continue;
            double pct = nz(i.getDiscountApplied()) / fs.getAmount() * 100;
            if (pct + 1e-9 < LARGE_DISCOUNT_PCT) continue;
            DiscountPolicy dp = i.getDiscountPolicy();
            items.add(new ExceptionItem("FEE_LARGE_DISCOUNT", pct >= 75 ? "HIGH" : "MEDIUM",
                    Math.round(pct) + "% discount on invoice #" + i.getInvoiceId(),
                    label(fs) + " · " + inr(nz(i.getDiscountApplied())) + " off " + inr(fs.getAmount())
                            + (dp != null ? " · " + dp.getName() : ""),
                    i.getStudentId(), "INVOICE", i.getInvoiceId(), r(nz(i.getDiscountApplied())), null, i.getInvoiceDate()));
        }

        // ── recent failed payments on invoices that are still open ──
        Map<Long, FeeInvoice> byId = invoices.stream().collect(Collectors.toMap(FeeInvoice::getInvoiceId, i -> i));
        txByInvoice.forEach((invoiceId, txs) -> {
            FeeInvoice i = byId.get(invoiceId);
            if (i == null || !open.test(i)) return;
            txs.stream().filter(t -> t.getStatus() == PaymentStatus.FAILURE && t.getPaymentDate() != null
                            && !t.getPaymentDate().isAfter(today)
                            && ChronoUnit.DAYS.between(t.getPaymentDate(), today) <= FAILED_PAYMENT_DAYS)
                    .max(Comparator.comparing(PaymentTransaction::getPaymentDate))
                    .ifPresent(t -> items.add(new ExceptionItem("FEE_PAYMENT_FAILED", "LOW",
                            "Failed payment on invoice #" + invoiceId,
                            inr(nz(t.getAmountPaid())) + " by " + t.getPaymentMode() + " failed on " + t.getPaymentDate()
                                    + " · invoice still unpaid",
                            i.getStudentId(), "INVOICE", invoiceId, r(nz(t.getAmountPaid())),
                            ChronoUnit.DAYS.between(t.getPaymentDate(), today), t.getPaymentDate())));
        });

        // ── facts for cross-service checks ──
        Set<Long> invoicedThisYear = invoices.stream()
                .filter(i -> i.getFeeStructure() != null && year.equals(i.getFeeStructure().getAcademicYear()))
                .map(FeeInvoice::getStudentId).collect(Collectors.toCollection(TreeSet::new));
        Map<Long, Double> dueOutstanding = new TreeMap<>();
        Map<Long, Long> futureUnpaid = new TreeMap<>();
        for (FeeInvoice i : invoices) {
            if (!open.test(i) || i.getDueDate() == null) continue;
            if (i.getDueDate().isAfter(today)) futureUnpaid.merge(i.getStudentId(), 1L, Long::sum);
            else dueOutstanding.merge(i.getStudentId(), r(unpaid.applyAsDouble(i)), (a, b) -> r(a + b));
        }
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("academicYear", year);
        facts.put("invoicedThisYear", invoicedThisYear);
        facts.put("dueOutstanding", dueOutstanding);
        facts.put("futureUnpaid", futureUnpaid);
        return new ServiceExceptions("payment", now, items, facts);
    }

    private static String label(FeeStructure fs) {
        if (fs == null) return "Fee";
        String type = fs.getFeeType() == null ? "Fee" : fs.getFeeType().name().charAt(0) + fs.getFeeType().name().substring(1).toLowerCase().replace('_', ' ');
        return type + " " + fs.getAcademicYear();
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
