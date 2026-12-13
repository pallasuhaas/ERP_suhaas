package com.studenthub.student_info_service.controllers;

import jakarta.validation.Valid;
import com.studenthub.student_info_service.data.model.Student;
import com.studenthub.student_info_service.data.model.StudentStatus;
import com.studenthub.student_info_service.dto.BulkUploadResponse;
import com.studenthub.student_info_service.service.StudentService;
import org.springframework.web.bind.annotation.*;

import com.studenthub.student_info_service.data.model.ExitReason;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/students")
public class StudentController {

    private final StudentService service;

    public StudentController(StudentService service) {
        this.service = service;
    }

    @GetMapping
    public List<Student> getAllStudents() {
        return service.getAllStudents();
    }

    @GetMapping("/archived")
    public List<Student> getArchived() {
        return service.getArchivedStudents();
    }

    /** Students who left (INACTIVE or TRANSFERRED), most recent first */
    @GetMapping("/left")
    public List<Student> getLeft() {
        return service.getLeftStudents();
    }

    public record ExitRequest(LocalDate exitDate, ExitReason exitReason) {}

    /** Mark an active student as left: body {exitDate, exitReason}. Status becomes TRANSFERRED or INACTIVE. */
    @PostMapping("/{id}/exit")
    public Student markLeft(@PathVariable Long id, @RequestBody ExitRequest body) {
        return service.markLeft(id, body.exitDate(), body.exitReason());
    }

    /** Put a student who left back on the roll */
    @PostMapping("/{id}/readmit")
    public Student readmit(@PathVariable Long id) {
        return service.readmit(id);
    }

    @GetMapping("/{id}")
    public Student getStudent(@PathVariable Long id) {
        return service.getStudentById(id);
    }

    @PostMapping
    public Student createStudent(@Valid @RequestBody Student student) {
        return service.createStudent(student);
    }

    @PostMapping("/bulk")
    public BulkUploadResponse bulkCreateStudents(@RequestBody List<Student> students) {
        return service.bulkCreate(students);
    }

    @PutMapping("/{id}")
    public Student updateStudent(@PathVariable Long id, @Valid @RequestBody Student student) {
        return service.updateStudent(id, student);
    }

    @PatchMapping("/{id}/status")
    public Student updateStatus(@PathVariable Long id, @RequestParam StudentStatus status) {
        return service.updateStatus(id, status);
    }

    // BUG-010: archives an active student; permanently deletes an archived one if no other service references it
    @DeleteMapping("/{id}")
    public java.util.Map<String, Object> deleteStudent(@PathVariable Long id) {
        return java.util.Map.of("studentId", id, "result", service.deleteStudent(id));
    }
}
