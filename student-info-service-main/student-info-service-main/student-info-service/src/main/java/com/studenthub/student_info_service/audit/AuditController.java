package com.studenthub.student_info_service.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

/** Read-only audit trail, newest first, paged (at most 100 per page). */
@RestController
@RequestMapping("/api/audit-events")
public class AuditController {

    private final AuditEventRepository repository;

    public AuditController(AuditEventRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public Page<AuditEvent> list(@RequestParam(required = false) String entityType, @RequestParam(required = false) Long entityId,
                                 @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        PageRequest p = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        if (entityType != null && entityId != null) return repository.findByEntityTypeAndEntityIdOrderByAtDesc(entityType, entityId, p);
        if (entityType != null) return repository.findByEntityTypeOrderByAtDesc(entityType, p);
        return repository.findAllByOrderByAtDesc(p);
    }
}
