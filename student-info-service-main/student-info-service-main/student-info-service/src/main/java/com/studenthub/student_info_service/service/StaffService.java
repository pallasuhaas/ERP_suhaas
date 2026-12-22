package com.studenthub.student_info_service.service;

import com.studenthub.student_info_service.audit.AuditService;
import com.studenthub.student_info_service.data.model.Staff;
import com.studenthub.student_info_service.data.model.StaffExitReason;
import com.studenthub.student_info_service.data.model.StaffStatus;
import com.studenthub.student_info_service.data.repository.StaffRepository;
import com.studenthub.student_info_service.exception.ResourceNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/** Staff records. Leaving and rejoining follow the same rules as students (StudentService.markLeft / readmit). */
@Service
public class StaffService {

    private final StaffRepository repository;
    private final AuditService audit;

    public StaffService(StaffRepository repository, AuditService audit) {
        this.repository = repository;
        this.audit = audit;
    }

    public List<Staff> getAll(StaffStatus status) {
        List<Staff> list = status == null ? repository.findAll() : repository.findByStatus(status);
        return list.stream().sorted(Comparator.comparing(Staff::getFirstName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Staff::getLastName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    public Staff getById(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Staff member not found with id: " + id));
    }

    public Staff create(Staff s) {
        normalise(s);
        ensureCodeFree(s, null);
        s.setStatus(StaffStatus.ACTIVE);       // a new record is always active; leaving goes through markLeft
        s.setExitDate(null);
        s.setExitReason(null);
        Staff saved = repository.save(s);
        audit.record("staff.create", "Staff", saved.getStaffId(), saved.getEmployeeCode() + " " + saved.getFirstName() + " " + saved.getLastName());
        return saved;
    }

    public Staff update(Long id, Staff updated) {
        Staff existing = getById(id);
        normalise(updated);
        ensureCodeFree(updated, id);
        if (existing.getExitDate() != null && updated.getJoiningDate() != null && updated.getJoiningDate().isAfter(existing.getExitDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Joining date cannot be after the leaving date (" + existing.getExitDate() + ").");
        }
        existing.setEmployeeCode(updated.getEmployeeCode());
        existing.setFirstName(updated.getFirstName());
        existing.setLastName(updated.getLastName());
        existing.setGender(updated.getGender());
        existing.setPhone(updated.getPhone());
        existing.setEmail(updated.getEmail());
        existing.setStaffType(updated.getStaffType());
        existing.setDepartment(updated.getDepartment());
        existing.setDesignation(updated.getDesignation());
        existing.setJoiningDate(updated.getJoiningDate());
        // status, exitDate and exitReason change only through markLeft / rejoin
        audit.record("staff.update", "Staff", id, existing.getEmployeeCode());
        return repository.save(existing);
    }

    public void delete(Long id) {
        Staff s = getById(id);
        repository.delete(s);
        audit.record("staff.delete", "Staff", id, s.getEmployeeCode() + " " + s.getFirstName() + " " + s.getLastName());
    }

    public Staff markLeft(Long id, LocalDate exitDate, StaffExitReason reason) {
        Staff s = getById(id);
        if (s.getStatus() != StaffStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an active staff member can be marked as left.");
        }
        if (exitDate == null || reason == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Leaving date and reason are required.");
        }
        if (exitDate.isAfter(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Leaving date cannot be in the future.");
        }
        if (s.getJoiningDate() != null && exitDate.isBefore(s.getJoiningDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Leaving date cannot be before the joining date (" + s.getJoiningDate() + ").");
        }
        s.setStatus(StaffStatus.LEFT);
        s.setExitDate(exitDate);
        s.setExitReason(reason);
        audit.record("staff.exit", "Staff", id, "left on " + exitDate + " (" + reason + ")");
        return repository.save(s);
    }

    public Staff rejoin(Long id) {
        Staff s = getById(id);
        if (s.getStatus() != StaffStatus.LEFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a staff member who has left can rejoin.");
        }
        s.setStatus(StaffStatus.ACTIVE);
        s.setExitDate(null);
        s.setExitReason(null);
        audit.record("staff.rejoin", "Staff", id, s.getEmployeeCode());
        return repository.save(s);
    }

    private static void normalise(Staff s) {
        if (s.getEmployeeCode() != null) s.setEmployeeCode(s.getEmployeeCode().trim().toUpperCase());
        if (s.getFirstName() != null) s.setFirstName(s.getFirstName().trim());
        if (s.getLastName() != null) s.setLastName(s.getLastName().trim());
        if (s.getDepartment() != null) s.setDepartment(s.getDepartment().trim());
        if (s.getDesignation() != null) s.setDesignation(s.getDesignation().trim());
        if (s.getEmail() != null && s.getEmail().isBlank()) s.setEmail(null);
    }

    private void ensureCodeFree(Staff s, Long ownId) {
        repository.findByEmployeeCode(s.getEmployeeCode())
                .filter(other -> !other.getStaffId().equals(ownId))
                .ifPresent(other -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Employee code '" + s.getEmployeeCode() + "' already exists.");
                });
    }
}
