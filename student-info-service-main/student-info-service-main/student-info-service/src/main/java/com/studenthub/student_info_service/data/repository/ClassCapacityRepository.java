package com.studenthub.student_info_service.data.repository;

import com.studenthub.student_info_service.data.model.ClassCapacity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ClassCapacityRepository extends JpaRepository<ClassCapacity, Long> {
    Optional<ClassCapacity> findByGradeLevelAndSection(String gradeLevel, String section);
}
