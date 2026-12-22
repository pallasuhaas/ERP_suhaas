package com.studenthub.student_info_service.academicyear;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FeeTermRepository extends JpaRepository<FeeTerm, Long> {
    List<FeeTerm> findByAcademicYearAcademicYearIdOrderByStartDate(Long academicYearId);
}
