package com.studenthub.student_info_service.inquiry;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** An admission enquiry, from the website form or entered by the office (walk-in, call, referral ...). */
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Entity
@Table(name = "inquiry", indexes = {
        @Index(name = "idx_inquiry_status", columnList = "status"),
        @Index(name = "idx_inquiry_phone", columnList = "phone"),
        @Index(name = "idx_inquiry_follow_up", columnList = "next_follow_up"),
        @Index(name = "idx_inquiry_created", columnList = "created_at")})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Inquiry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "inquiry_id")
    private Long inquiryId;

    @Column(name = "parent_name", nullable = false, length = 100)
    @NotBlank
    @Size(max = 100)
    private String parentName;

    /** 10 digits (spaces, dashes and a leading +91 are removed) */
    @Column(name = "phone", nullable = false, length = 10)
    @NotBlank
    @Pattern(regexp = "\\d{10}", message = "must be 10 digits")
    private String phone;

    @Column(name = "email", length = 120)
    @Email
    @Size(max = 120)
    private String email;

    @Column(name = "child_name", nullable = false, length = 100)
    @NotBlank
    @Size(max = 100)
    private String childName;

    @Column(name = "child_dob")
    @Past(message = "must be in the past")
    private LocalDate childDob;

    @Column(name = "grade_sought", nullable = false, length = 2)
    @NotBlank
    @Pattern(regexp = "([1-9]|1[0-2])", message = "must be a grade from 1 to 12")
    private String gradeSought;

    @Column(name = "academic_year", nullable = false, length = 7)
    @Pattern(regexp = "\\d{4}-\\d{2}", message = "must look like 2026-27")
    private String academicYear;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20, columnDefinition = "varchar(20)")
    private InquirySource source;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20, columnDefinition = "varchar(20)")
    private InquiryStatus status;

    @Column(name = "assigned_staff_id")
    private Long assignedStaffId;

    @Column(name = "next_follow_up")
    private LocalDate nextFollowUp;

    @Column(name = "lost_reason", length = 200)
    @Size(max = 200)
    private String lostReason;

    /** what the parent wrote on the website form, or the office's first note */
    @Column(name = "message", length = 1000)
    @Size(max = 1000)
    private String message;

    /** set when the enquiry turns into an admission */
    @Column(name = "student_id")
    private Long studentId;

    /** an earlier enquiry with the same phone and child name in the last 60 days, if any */
    @Column(name = "possible_duplicate_of")
    private Long possibleDuplicateOf;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "last_activity_at")
    private LocalDateTime lastActivityAt;

    @PrePersist
    void onCreate() {
        createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
        updatedAt = LocalDateTime.now();
        lastActivityAt = lastActivityAt == null ? createdAt : lastActivityAt;
        if (status == null) status = InquiryStatus.NEW;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public void setPhone(String v) {
        if (v == null) { phone = null; return; }
        String d = v.replaceAll("[\\s()-]", "");
        if (d.startsWith("+91")) d = d.substring(3);
        else if (d.length() == 12 && d.startsWith("91")) d = d.substring(2);
        phone = d;
    }

    public void setEmail(String v) { email = v == null || v.isBlank() ? null : v.trim(); }
    public void setMessage(String v) { message = v == null || v.isBlank() ? null : v.trim(); }
    public void setParentName(String v) { parentName = v == null ? null : v.trim().replaceAll("\\s+", " "); }
    public void setChildName(String v) { childName = v == null ? null : v.trim().replaceAll("\\s+", " "); }
    public void setGradeSought(String v) { gradeSought = v == null ? null : v.trim().replaceFirst("^0+(?=\\d)", ""); }
}
