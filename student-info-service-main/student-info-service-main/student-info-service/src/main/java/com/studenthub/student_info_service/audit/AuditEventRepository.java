package com.studenthub.student_info_service.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {
    Page<AuditEvent> findByEntityTypeOrderByAtDesc(String entityType, Pageable pageable);

    Page<AuditEvent> findByEntityTypeAndEntityIdOrderByAtDesc(String entityType, Long entityId, Pageable pageable);

    Page<AuditEvent> findAllByOrderByAtDesc(Pageable pageable);
}
