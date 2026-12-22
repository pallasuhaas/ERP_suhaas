package com.studenthub.student_info_service.audit;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Who changed what, and when. Written by AuditService; read by GET /api/audit-events. */
@Entity
@Table(name = "audit_event", indexes = {
        @Index(name = "idx_audit_entity", columnList = "entity_type,entity_id"),
        @Index(name = "idx_audit_at", columnList = "at")})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_event_id")
    private Long auditEventId;

    /** until real login exists this is the portal's X-Actor header ("Admin", "Management") or "System" */
    @Column(name = "actor", nullable = false, length = 60)
    private String actor;

    /** module.action, e.g. staff.exit */
    @Column(name = "action", nullable = false, length = 60)
    private String action;

    @Column(name = "entity_type", nullable = false, length = 40)
    private String entityType;

    @Column(name = "entity_id")
    private Long entityId;

    @Column(name = "summary", length = 300)
    private String summary;

    @Column(name = "ip", length = 45)
    private String ip;

    @Column(name = "at", nullable = false)
    private LocalDateTime at;
}
