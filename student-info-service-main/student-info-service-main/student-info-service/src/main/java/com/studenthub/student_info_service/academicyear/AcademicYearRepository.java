package com.studenthub.student_info_service.academicyear;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AcademicYearRepository extends JpaRepository<AcademicYear, Long> {
    Optional<AcademicYear> findByYearLabel(String yearLabel);

    Optional<AcademicYear> findFirstByCurrentTrue();
}
