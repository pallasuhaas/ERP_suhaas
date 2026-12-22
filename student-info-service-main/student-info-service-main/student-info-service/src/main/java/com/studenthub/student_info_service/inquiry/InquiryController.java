package com.studenthub.student_info_service.inquiry;

import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * The admissions office's enquiry pipeline (admin portal).
 * The website form posts to /api/public/inquiries instead, the only enquiry endpoint meant to be public.
 */
@RestController
public class InquiryController {

    private final InquiryService service;

    public InquiryController(InquiryService service) {
        this.service = service;
    }

    @GetMapping("/api/inquiries")
    public Page<InquiryService.View> list(@RequestParam(required = false) String status,
                                          @RequestParam(required = false) InquirySource source,
                                          @RequestParam(required = false) String grade,
                                          @RequestParam(required = false) String assigned,
                                          @RequestParam(defaultValue = "false") boolean due,
                                          @RequestParam(required = false) String q,
                                          @RequestParam(defaultValue = "created") String sort,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "50") int size) {
        return service.list(status, source, grade, assigned, due, q, sort, page, size);
    }

    @GetMapping("/api/inquiries/summary")
    public InquiryService.Summary summary() {
        return service.summary();
    }

    @GetMapping("/api/inquiries/{id}")
    public InquiryService.View get(@PathVariable Long id) {
        return service.get(id);
    }

    @PostMapping("/api/inquiries")
    @ResponseStatus(HttpStatus.CREATED)
    public InquiryService.View create(@Valid @RequestBody Inquiry inquiry) {
        return service.create(inquiry);
    }

    @PutMapping("/api/inquiries/{id}")
    public InquiryService.View update(@PathVariable Long id, @Valid @RequestBody Inquiry inquiry) {
        return service.update(id, inquiry);
    }

    @PostMapping("/api/inquiries/{id}/status")
    public InquiryService.View status(@PathVariable Long id, @RequestBody InquiryService.StatusRequest body) {
        return service.changeStatus(id, body);
    }

    @PostMapping("/api/inquiries/{id}/activities")
    public InquiryService.View activity(@PathVariable Long id, @RequestBody InquiryService.ActivityRequest body) {
        return service.addActivity(id, body);
    }

    @PostMapping("/api/inquiries/{id}/assign")
    public InquiryService.View assign(@PathVariable Long id, @RequestBody InquiryService.AssignRequest body) {
        return service.assign(id, body);
    }

    /** details to start the admission with; changes nothing */
    @PostMapping("/api/inquiries/{id}/convert")
    public InquiryService.Prefill convert(@PathVariable Long id) {
        return service.convert(id);
    }

    @PostMapping("/api/inquiries/{id}/admitted")
    public InquiryService.View admitted(@PathVariable Long id, @RequestBody InquiryService.AdmittedRequest body) {
        return service.markAdmitted(id, body);
    }

    @DeleteMapping("/api/inquiries/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    /**
     * Public (no login): the school website's enquiry form. Rate-limited per IP; a filled honeypot field or a form
     * submitted faster than a person could fill it is accepted but not saved. The answer reveals nothing either way.
     */
    @PostMapping("/api/public/inquiries")
    public ResponseEntity<Map<String, String>> submit(@RequestBody InquiryService.PublicRequest body) {
        service.submitPublic(body);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(Map.of("message", "Thank you! We've received your enquiry and the school office will contact you soon."));
    }
}
