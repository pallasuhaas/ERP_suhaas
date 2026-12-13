package com.studenthub.student_info_service.data.model;

/** Why a student left the school (recorded with "mark as left" in the admin portal). */
public enum ExitReason {
    TRANSFERRED,   // moved to another school
    RELOCATED,     // family moved away
    FEE_ISSUES,
    ACADEMIC,
    OTHER
}
