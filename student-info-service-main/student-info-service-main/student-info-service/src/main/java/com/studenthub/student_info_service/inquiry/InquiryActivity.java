package com.studenthub.student_info_service.inquiry;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** One entry on an enquiry's timeline: a call, visit, note, or a status change / assignment. */
@Entity
@Table(name = "inquiry_activity", indexes = @Index(name = "idx_inquiry_activity_inquiry", columnList = "inquiry_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InquiryActivity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "activity_id")
    private Long activityId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "inquiry_id", nullable = false)
    private Inquiry inquiry;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20, columnDefinition = "varchar(20)")
    private ActivityType type;

    @Column(name = "note", length = 1000)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 20, columnDefinition = "varchar(20)")
    private InquiryStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", length = 20, columnDefinition = "varchar(20)")
    private InquiryStatus toStatus;

    @Column(name = "actor", nullable = false, length = 60)
    private String actor;

    @Column(name = "at", nullable = false)
    private LocalDateTime at;
}
