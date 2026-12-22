package com.studenthub.student_info_service.inquiry;

/** CALL / VISIT / EMAIL / NOTE are logged by staff; CREATED / STATUS_CHANGE / ASSIGNED are written by the system. */
public enum ActivityType {
    CALL, VISIT, EMAIL, NOTE, CREATED, STATUS_CHANGE, ASSIGNED
}
