package com.studenthub.student_info_service.controllers;

import com.studenthub.student_info_service.data.model.ClassCapacity;
import com.studenthub.student_info_service.service.ClassCapacityService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Seats per class (grade + section). Set by the admin; read by management enrollment analytics. */
@RestController
@RequestMapping("/api/class-capacities")
public class ClassCapacityController {

    private final ClassCapacityService service;

    public ClassCapacityController(ClassCapacityService service) {
        this.service = service;
    }

    @GetMapping
    public List<ClassCapacity> getAll() {
        return service.getAll();
    }

    @GetMapping("/{id}")
    public ClassCapacity get(@PathVariable Long id) {
        return service.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClassCapacity create(@Valid @RequestBody ClassCapacity c) {
        return service.create(c);
    }

    @PutMapping("/{id}")
    public ClassCapacity update(@PathVariable Long id, @Valid @RequestBody ClassCapacity c) {
        return service.update(id, c);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}
