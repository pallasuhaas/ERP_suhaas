package com.studenthub.student_info_service.inquiry;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InquiryActivityRepository extends JpaRepository<InquiryActivity, Long> {
    List<InquiryActivity> findByInquiryInquiryIdOrderByAtDescActivityIdDesc(Long inquiryId);

    void deleteByInquiryInquiryId(Long inquiryId);
}
