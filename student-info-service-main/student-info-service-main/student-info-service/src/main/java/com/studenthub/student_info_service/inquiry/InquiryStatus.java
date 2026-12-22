package com.studenthub.student_info_service.inquiry;

/** NEW -> CONTACTED -> VISIT_SCHEDULED -> APPLIED -> ADMITTED; LOST from any open step (and back, to reopen). */
public enum InquiryStatus {
    NEW, CONTACTED, VISIT_SCHEDULED, APPLIED, ADMITTED, LOST;

    public boolean isOpen() {
        return this != ADMITTED && this != LOST;
    }
}
