package com.studenthub.student_info_service.controllers;

import com.studenthub.student_info_service.data.model.Staff;
import com.studenthub.student_info_service.data.model.StaffExitReason;
import com.studenthub.student_info_service.data.model.StaffStatus;
import com.studenthub.student_info_service.service.StaffService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** Teachers and non-teaching staff. Maintained in the admin portal. */
@RestController
@RequestMapping("/api/staff")
public class StaffController {

    private final StaffService service;

    public StaffController(StaffService service) {
        this.service = service;
    }

    @GetMapping
    public List<Staff> getAll(@RequestParam(required = false) StaffStatus status) {
        return service.getAll(status);
    }

    @GetMapping("/{id}")
    public Staff get(@PathVariable Long id) {
        return service.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Staff create(@Valid @RequestBody Staff staff) {
        return service.create(staff);
    }

    @PutMapping("/{id}")
    public Staff update(@PathVariable Long id, @Valid @RequestBody Staff staff) {
        return service.update(id, staff);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    public record ExitRequest(LocalDate exitDate, StaffExitReason exitReason) {}

    /** Body {exitDate, exitReason}. Status becomes LEFT. */
    @PostMapping("/{id}/exit")
    public Staff markLeft(@PathVariable Long id, @RequestBody ExitRequest body) {
        return service.markLeft(id, body.exitDate(), body.exitReason());
    }

    @PostMapping("/{id}/rejoin")
    public Staff rejoin(@PathVariable Long id) {
        return service.rejoin(id);
    }
}
