package com.studenthub.student_info_service.data.repository;

import com.studenthub.student_info_service.data.model.Staff;
import com.studenthub.student_info_service.data.model.StaffStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StaffRepository extends JpaRepository<Staff, Long> {
    Optional<Staff> findByEmployeeCode(String employeeCode);

    List<Staff> findByStatus(StaffStatus status);
}
