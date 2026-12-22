package com.studenthub.student_info_service.academicyear;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Academic years for the admin portal (Settings) and every form that needs a year. */
@RestController
public class AcademicYearController {

    private final AcademicYearService service;

    public AcademicYearController(AcademicYearService service) {
        this.service = service;
    }

    @GetMapping("/api/academic-years")
    public List<AcademicYear> list() {
        return service.list();
    }

    @GetMapping("/api/academic-years/current")
    public AcademicYear current() {
        return service.current();
    }

    @PostMapping("/api/academic-years")
    @ResponseStatus(HttpStatus.CREATED)
    public AcademicYear create(@Valid @RequestBody AcademicYear year) {
        return service.create(year);
    }

    @PutMapping("/api/academic-years/{id}")
    public AcademicYear update(@PathVariable Long id, @Valid @RequestBody AcademicYear year) {
        return service.update(id, year);
    }

    @PostMapping("/api/academic-years/{id}/make-current")
    public AcademicYear makeCurrent(@PathVariable Long id) {
        return service.makeCurrent(id);
    }

    @DeleteMapping("/api/academic-years/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    @GetMapping("/api/academic-years/{id}/terms")
    public List<FeeTerm> terms(@PathVariable Long id) {
        return service.terms(id);
    }

    @PostMapping("/api/academic-years/{id}/terms")
    @ResponseStatus(HttpStatus.CREATED)
    public FeeTerm addTerm(@PathVariable Long id, @Valid @RequestBody FeeTerm term) {
        return service.addTerm(id, term);
    }

    @PutMapping("/api/academic-years/terms/{termId}")
    public FeeTerm updateTerm(@PathVariable Long termId, @Valid @RequestBody FeeTerm term) {
        return service.updateTerm(termId, term);
    }

    @DeleteMapping("/api/academic-years/terms/{termId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTerm(@PathVariable Long termId) {
        service.deleteTerm(termId);
    }

    public record PublicYear(String label, boolean current) {}

    /** Public (no login, rate-limited): the years a parent can enquire about, for the website enquiry form. */
    @GetMapping("/api/public/academic-years")
    public List<PublicYear> publicYears() {
        AcademicYear cur = service.current();
        return service.list().stream().filter(y -> !y.getEndDate().isBefore(cur.getStartDate()))
                .sorted(java.util.Comparator.comparing(AcademicYear::getStartDate))
                .map(y -> new PublicYear(y.getYearLabel(), y.getYearLabel().equals(cur.getYearLabel()))).toList();
    }
}
