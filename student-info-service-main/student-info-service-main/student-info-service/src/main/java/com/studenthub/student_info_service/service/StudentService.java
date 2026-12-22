package com.studenthub.student_info_service.service;

import com.studenthub.student_info_service.exception.ResourceNotFoundException;
import com.studenthub.student_info_service.data.model.Student;
import com.studenthub.student_info_service.data.model.StudentStatus;
import com.studenthub.student_info_service.data.model.ExitReason;
import java.time.LocalDate;
import com.studenthub.student_info_service.client.CrossServiceRecords;
import com.studenthub.student_info_service.audit.AuditService;
import com.studenthub.student_info_service.data.repository.*;
import org.springframework.transaction.annotation.Transactional;
import com.studenthub.student_info_service.dto.BulkUploadResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class StudentService {

    private final StudentRepository repository;
    private final GuardianRepository guardianRepository;
    private final AddressRepository addressRepository;
    private final ContactInfoRepository contactInfoRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final StudentProfileSnapshotRepository snapshotRepository;
    private final UserAccountRepository userAccountRepository;
    private final CrossServiceRecords crossServiceRecords;
    private final DocumentStorageService documentStorage;
    private final AuditService audit;

    public StudentService(StudentRepository repository,
                          GuardianRepository guardianRepository,
                          AddressRepository addressRepository,
                          ContactInfoRepository contactInfoRepository,
                          EnrollmentRepository enrollmentRepository,
                          StudentProfileSnapshotRepository snapshotRepository,
                          UserAccountRepository userAccountRepository,
                          CrossServiceRecords crossServiceRecords,
                          DocumentStorageService documentStorage,
                          AuditService audit) {
        this.repository = repository;
        this.guardianRepository = guardianRepository;
        this.addressRepository = addressRepository;
        this.contactInfoRepository = contactInfoRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.snapshotRepository = snapshotRepository;
        this.userAccountRepository = userAccountRepository;
        this.crossServiceRecords = crossServiceRecords;
        this.documentStorage = documentStorage;
        this.audit = audit;
    }

    public List<Student> getAllStudents() {
        return repository.findAll();
    }

    public Student getStudentById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found with id: " + id));
    }

    public Student createStudent(Student student) {
        ensureAdmissionNumberFree(student, null);
        normaliseNew(student);
        return repository.save(student);
    }

    /** A new student is active unless the client says otherwise; exit fields only make sense for one who left. */
    private static void normaliseNew(Student s) {
        if (s.getStatus() == null || s.getStatus() == StudentStatus.ACTIVE || s.getStatus() == StudentStatus.ARCHIVED) {
            if (s.getStatus() == null) s.setStatus(StudentStatus.ACTIVE);
            if (s.getStatus() == StudentStatus.ACTIVE) { s.setExitDate(null); s.setExitReason(null); }
        } else {
            StudentStatus target = s.getStatus();
            s.setStatus(StudentStatus.ACTIVE);
            applyStatus(s, target);
        }
    }

    // BUG-009: clear 409 instead of a raw unique-constraint 500
    private void ensureAdmissionNumberFree(Student student, Long ownId) {
        if (student.getAdmissionNumber() == null) return;
        student.setAdmissionNumber(student.getAdmissionNumber().trim());
        repository.findByAdmissionNumber(student.getAdmissionNumber())
                .filter(other -> !other.getStudentId().equals(ownId))
                .ifPresent(other -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Admission number '" + student.getAdmissionNumber() + "' already exists.");
                });
    }

    // Saves each student independently; rows whose admissionNumber already exists
    // (in the DB or earlier in the same upload) or that fail to persist are skipped.
    public BulkUploadResponse bulkCreate(List<Student> students) {
        List<Student> saved = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (Student student : students) {
            String admissionNumber = student.getAdmissionNumber();
            if (admissionNumber == null || admissionNumber.isBlank()
                    || !seen.add(admissionNumber)
                    || repository.findByAdmissionNumber(admissionNumber).isPresent()) {
                skipped.add(admissionNumber);
                continue;
            }
            try {
                normaliseNew(student);
                saved.add(repository.save(student));
            } catch (DataIntegrityViolationException | jakarta.validation.ConstraintViolationException e) {
                // duplicate, or a row that breaks a validation rule (e.g. future DOB): skip it, keep the rest
                skipped.add(admissionNumber);
            }
        }
        return new BulkUploadResponse(saved.size(), skipped.size(), saved, skipped);
    }

    public Student updateStudent(Long id, Student updated) {
        Student existing = getStudentById(id);
        ensureAdmissionNumberFree(updated, id);

        existing.setFirstName(updated.getFirstName());
        existing.setLastName(updated.getLastName());
        existing.setDateOfBirth(updated.getDateOfBirth());
        existing.setGender(updated.getGender());
        existing.setAdmissionNumber(updated.getAdmissionNumber());
        existing.setAdmissionDate(updated.getAdmissionDate());
        existing.setGradeLevel(updated.getGradeLevel());
        existing.setSection(updated.getSection());
        existing.setAaparNumber(updated.getAaparNumber());
        existing.setBloodGroup(updated.getBloodGroup());
        existing.setMedicalNotes(updated.getMedicalNotes());
        existing.setSpecialNotes(updated.getSpecialNotes());
        // exitDate / exitReason are deliberately not copied: they change only through markLeft / readmit / status
        if (updated.getStatus() != null && updated.getStatus() != existing.getStatus()) applyStatus(existing, updated.getStatus());

        return repository.save(existing);
    }

    public Student updateStatus(Long id, StudentStatus status) {
        Student s = getStudentById(id);
        applyStatus(s, status);
        return repository.save(s);
    }

    /**
     * Keeps status and the exit fields consistent, whichever endpoint changes the status:
     *  - ACTIVE on an archived student who had left -> back to INACTIVE/TRANSFERRED (restore undoes the archive only)
     *  - ACTIVE otherwise                          -> on the roll again, exit fields cleared (re-admission)
     *  - INACTIVE / TRANSFERRED without an exit    -> exit recorded as today (reason TRANSFERRED or OTHER)
     *  - ARCHIVED                                  -> exit fields kept, so a restore returns the student as they were
     */
    private static void applyStatus(Student s, StudentStatus target) {
        if (target == StudentStatus.ACTIVE) {
            if (s.getStatus() == StudentStatus.ARCHIVED && s.getExitDate() != null) {
                s.setStatus(leftStatus(s.getExitReason()));
                return;
            }
            s.setExitDate(null);
            s.setExitReason(null);
        } else if (target == StudentStatus.INACTIVE || target == StudentStatus.TRANSFERRED) {
            if (s.getExitDate() == null) {
                s.setExitDate(LocalDate.now());
                s.setExitReason(target == StudentStatus.TRANSFERRED ? ExitReason.TRANSFERRED : ExitReason.OTHER);
            }
        }
        s.setStatus(target);
    }

    private static StudentStatus leftStatus(ExitReason reason) {
        return reason == ExitReason.TRANSFERRED ? StudentStatus.TRANSFERRED : StudentStatus.INACTIVE;
    }

    /** Records that an active student left the school on exitDate for exitReason. */
    public Student markLeft(Long id, LocalDate exitDate, ExitReason exitReason) {
        Student s = getStudentById(id);
        if (s.getStatus() != StudentStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only an active student can be marked as left (this student is " + s.getStatus() + ").");
        }
        if (exitDate == null || exitReason == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Leaving date and reason are required.");
        }
        if (exitDate.isAfter(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Leaving date cannot be in the future.");
        }
        if (s.getAdmissionDate() != null && exitDate.isBefore(s.getAdmissionDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Leaving date cannot be before the admission date (" + s.getAdmissionDate() + ").");
        }
        s.setExitDate(exitDate);
        s.setExitReason(exitReason);
        s.setStatus(leftStatus(exitReason));
        audit.record("student.exit", "Student", id, "left on " + exitDate + " (" + exitReason + ")");
        return repository.save(s);
    }

    /** Puts a student who left back on the roll (clears the leaving date and reason). */
    public Student readmit(Long id) {
        Student s = getStudentById(id);
        if (s.getStatus() != StudentStatus.INACTIVE && s.getStatus() != StudentStatus.TRANSFERRED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a student who has left can be re-admitted (this student is " + s.getStatus() + ").");
        }
        applyStatus(s, StudentStatus.ACTIVE);
        audit.record("student.readmit", "Student", id, s.getAdmissionNumber());
        return repository.save(s);
    }

    public List<Student> getLeftStudents() {
        List<Student> left = new ArrayList<>(repository.findByStatus(StudentStatus.INACTIVE));
        left.addAll(repository.findByStatus(StudentStatus.TRANSFERRED));
        left.sort(java.util.Comparator.comparing(Student::getExitDate, java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));
        return left;
    }

    public List<Student> getArchivedStudents() {
        return repository.findByStatus(StudentStatus.ARCHIVED);
    }

    /**
     * BUG-010 soft delete.
     * - Active student  -> archived (nothing is removed, other services keep valid references). Returns "ARCHIVED".
     * - Archived student -> removed for good, together with its guardians/addresses/contacts/enrollments/snapshots/
     *   user account and uploaded documents, but only if payment/transport/notification hold no records for it (409 otherwise). Returns "DELETED".
     */
    @Transactional
    public String deleteStudent(Long id) {
        Student student = getStudentById(id);
        if (student.getStatus() != StudentStatus.ARCHIVED) {
            student.setStatus(StudentStatus.ARCHIVED);
            repository.save(student);
            audit.record("student.archive", "Student", id, student.getAdmissionNumber());
            return "ARCHIVED";
        }
        List<String> parts = new ArrayList<>();
        crossServiceRecords.countFor(id).forEach((kind, n) -> { if (n > 0) parts.add(n + " " + kind + (n == 1 ? "" : "s")); });
        if (!parts.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Student still has " + String.join(", ", parts)
                    + " in other services, so they stay archived. Remove those records first to delete permanently.");
        }
        guardianRepository.deleteByStudentStudentId(id);
        addressRepository.deleteByStudentStudentId(id);
        contactInfoRepository.deleteByStudentStudentId(id);
        enrollmentRepository.deleteByStudentStudentId(id);
        snapshotRepository.deleteByStudentStudentId(id);
        userAccountRepository.findByStudentStudentId(id).ifPresent(userAccountRepository::delete);
        documentStorage.deleteForStudent(id);          // uploaded student documents and their files
        repository.delete(student);
        audit.record("student.delete", "Student", id, student.getAdmissionNumber() + " deleted permanently");
        return "DELETED";
    }
}