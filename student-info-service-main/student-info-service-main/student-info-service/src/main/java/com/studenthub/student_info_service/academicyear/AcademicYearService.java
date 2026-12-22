package com.studenthub.student_info_service.academicyear;

import com.studenthub.student_info_service.audit.AuditService;
import com.studenthub.student_info_service.exception.ResourceNotFoundException;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;

/**
 * BUG-020b: academic years in one place instead of "2025-26" hard-coded in the portals.
 * On first start the table is filled with last, this and next year (April to March), this year marked current.
 */
@Service
public class AcademicYearService implements ApplicationRunner {

    private final AcademicYearRepository repository;
    private final FeeTermRepository termRepository;
    private final AuditService audit;

    public AcademicYearService(AcademicYearRepository repository, FeeTermRepository termRepository, AuditService audit) {
        this.repository = repository;
        this.termRepository = termRepository;
        this.audit = audit;
    }

    /** Dec 2026 -> 2026 (the year the academic year started) */
    static int startYearOf(LocalDate d) {
        return d.getMonthValue() >= 4 ? d.getYear() : d.getYear() - 1;
    }

    static String label(int startYear) {
        return startYear + "-" + String.format("%02d", (startYear + 1) % 100);
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (repository.count() > 0) return;
        int y = startYearOf(LocalDate.now());
        for (int s = y - 1; s <= y + 1; s++) {
            repository.save(AcademicYear.builder().yearLabel(label(s)).startDate(LocalDate.of(s, 4, 1))
                    .endDate(LocalDate.of(s + 1, 3, 31)).current(s == y).build());
        }
    }

    public List<AcademicYear> list() {
        return repository.findAll().stream().sorted(Comparator.comparing(AcademicYear::getStartDate).reversed()).toList();
    }

    /** The year marked current, or (if none is marked) the April-March year containing today. */
    public AcademicYear current() {
        return repository.findFirstByCurrentTrue().orElseGet(() -> {
            int y = startYearOf(LocalDate.now());
            return AcademicYear.builder().yearLabel(label(y)).startDate(LocalDate.of(y, 4, 1)).endDate(LocalDate.of(y + 1, 3, 31)).current(true).build();
        });
    }

    public AcademicYear get(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Academic year not found with id: " + id));
    }

    @Transactional
    public AcademicYear create(AcademicYear y) {
        validate(y, null);
        boolean makeCurrent = y.isCurrent();
        y.setCurrent(false);
        AcademicYear saved = repository.save(y);
        audit.record("academic-year.create", "AcademicYear", saved.getAcademicYearId(), saved.getYearLabel());
        return makeCurrent ? makeCurrent(saved.getAcademicYearId()) : saved;
    }

    @Transactional
    public AcademicYear update(Long id, AcademicYear changes) {
        AcademicYear y = get(id);
        validate(changes, id);
        y.setYearLabel(changes.getYearLabel());
        y.setStartDate(changes.getStartDate());
        y.setEndDate(changes.getEndDate());
        for (FeeTerm t : termRepository.findByAcademicYearAcademicYearIdOrderByStartDate(id)) {
            if (t.getStartDate().isBefore(y.getStartDate()) || t.getEndDate().isAfter(y.getEndDate())) {
                throw bad("Term '" + t.getTermName() + "' would fall outside the new dates. Change or delete it first.");
            }
        }
        audit.record("academic-year.update", "AcademicYear", id, y.getYearLabel());
        AcademicYear saved = repository.save(y);
        return changes.isCurrent() && !saved.isCurrent() ? makeCurrent(id) : saved;
    }

    @Transactional
    public AcademicYear makeCurrent(Long id) {
        AcademicYear y = get(id);
        repository.findAll().forEach(o -> { if (o.isCurrent() && !o.getAcademicYearId().equals(id)) { o.setCurrent(false); repository.save(o); } });
        y.setCurrent(true);
        audit.record("academic-year.make-current", "AcademicYear", id, y.getYearLabel());
        return repository.save(y);
    }

    @Transactional
    public void delete(Long id) {
        AcademicYear y = get(id);
        if (y.isCurrent()) throw new ResponseStatusException(HttpStatus.CONFLICT, "The current academic year can't be deleted. Make another year current first.");
        termRepository.deleteAll(termRepository.findByAcademicYearAcademicYearIdOrderByStartDate(id));   // "and all its terms"
        repository.delete(y);
        audit.record("academic-year.delete", "AcademicYear", id, y.getYearLabel());
    }

    private void validate(AcademicYear y, Long ownId) {
        String l = y.getYearLabel().trim();
        int first = Integer.parseInt(l.substring(0, 4)), second = Integer.parseInt(l.substring(5));
        if (second != (first + 1) % 100) throw bad("Label must be two consecutive years, like " + label(first) + ".");
        y.setYearLabel(l);
        if (!y.getEndDate().isAfter(y.getStartDate())) throw bad("End date must be after the start date.");
        if (ChronoUnit.DAYS.between(y.getStartDate(), y.getEndDate()) > 400) throw bad("An academic year can't be longer than 400 days.");
        if (y.getStartDate().getYear() != first) throw bad("The start date should fall in " + first + ".");
        repository.findByYearLabel(l).filter(o -> !o.getAcademicYearId().equals(ownId))
                .ifPresent(o -> { throw new ResponseStatusException(HttpStatus.CONFLICT, "Academic year " + l + " already exists."); });
        for (AcademicYear o : repository.findAll()) {
            if (o.getAcademicYearId().equals(ownId)) continue;
            if (!y.getStartDate().isAfter(o.getEndDate()) && !y.getEndDate().isBefore(o.getStartDate())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "These dates overlap with " + o.getYearLabel() + ".");
            }
        }
    }

    // ── fee terms (e.g. April-July, August-November, December-March) ──

    public List<FeeTerm> terms(Long yearId) {
        get(yearId);
        return termRepository.findByAcademicYearAcademicYearIdOrderByStartDate(yearId);
    }

    @Transactional
    public FeeTerm addTerm(Long yearId, FeeTerm t) {
        AcademicYear y = get(yearId);
        t.setAcademicYear(y);
        validateTerm(t, null);
        FeeTerm saved = termRepository.save(t);
        audit.record("academic-year.term-create", "FeeTerm", saved.getTermId(), y.getYearLabel() + " " + t.getTermName());
        return saved;
    }

    @Transactional
    public FeeTerm updateTerm(Long termId, FeeTerm changes) {
        FeeTerm t = termRepository.findById(termId).orElseThrow(() -> new ResourceNotFoundException("Term not found with id: " + termId));
        changes.setAcademicYear(t.getAcademicYear());
        validateTerm(changes, termId);
        t.setTermName(changes.getTermName());
        t.setStartDate(changes.getStartDate());
        t.setEndDate(changes.getEndDate());
        t.setFeePercentage(changes.getFeePercentage());
        audit.record("academic-year.term-update", "FeeTerm", termId, t.getTermName());
        return termRepository.save(t);
    }

    @Transactional
    public void deleteTerm(Long termId) {
        FeeTerm t = termRepository.findById(termId).orElseThrow(() -> new ResourceNotFoundException("Term not found with id: " + termId));
        termRepository.delete(t);
        audit.record("academic-year.term-delete", "FeeTerm", termId, t.getTermName());
    }

    private void validateTerm(FeeTerm t, Long ownId) {
        AcademicYear y = t.getAcademicYear();
        t.setTermName(t.getTermName().trim());
        if (!t.getEndDate().isAfter(t.getStartDate())) throw bad("Term end date must be after its start date.");
        if (t.getStartDate().isBefore(y.getStartDate()) || t.getEndDate().isAfter(y.getEndDate())) {
            throw bad("The term must fall within " + y.getYearLabel() + " (" + y.getStartDate() + " to " + y.getEndDate() + ").");
        }
        double pct = 0;
        for (FeeTerm o : termRepository.findByAcademicYearAcademicYearIdOrderByStartDate(y.getAcademicYearId())) {
            if (o.getTermId().equals(ownId)) continue;
            if (o.getTermName().equalsIgnoreCase(t.getTermName())) throw new ResponseStatusException(HttpStatus.CONFLICT, "A term called '" + t.getTermName() + "' already exists in " + y.getYearLabel() + ".");
            if (!t.getStartDate().isAfter(o.getEndDate()) && !t.getEndDate().isBefore(o.getStartDate())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "These dates overlap with term '" + o.getTermName() + "'.");
            }
            if (o.getFeePercentage() != null) pct += o.getFeePercentage();
        }
        if (t.getFeePercentage() != null && pct + t.getFeePercentage() > 100.0001) {
            throw bad("Fee percentages of the terms would add up to more than 100% (" + Math.round((pct + t.getFeePercentage()) * 100) / 100.0 + "%).");
        }
    }

    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }
}
