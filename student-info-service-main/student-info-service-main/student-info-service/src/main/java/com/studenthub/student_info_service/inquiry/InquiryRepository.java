package com.studenthub.student_info_service.inquiry;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface InquiryRepository extends JpaRepository<Inquiry, Long>, JpaSpecificationExecutor<Inquiry> {
    List<Inquiry> findByPhoneAndCreatedAtAfterOrderByCreatedAtAsc(String phone, LocalDateTime after);

    Optional<Inquiry> findFirstByStudentId(Long studentId);

    List<Inquiry> findByStatusIn(List<InquiryStatus> statuses);
}
