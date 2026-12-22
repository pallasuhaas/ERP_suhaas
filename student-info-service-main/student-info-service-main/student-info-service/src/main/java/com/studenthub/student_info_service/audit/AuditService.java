package com.studenthub.student_info_service.audit;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

/**
 * Records changes made through the API. The actor is the X-Actor header the portals send ("Admin", "Management"),
 * which the future login will replace with the signed-in user. Auditing never breaks the change being audited.
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private final AuditEventRepository repository;

    public AuditService(AuditEventRepository repository) {
        this.repository = repository;
    }

    public void record(String action, String entityType, Long entityId, String summary) {
        try {
            HttpServletRequest req = currentRequest();
            String actor = req == null ? "System" : clean(req.getHeader("X-Actor"), "Unknown");
            String ip = req == null ? null : req.getRemoteAddr();
            repository.save(AuditEvent.builder().actor(actor).action(action).entityType(entityType).entityId(entityId)
                    .summary(summary == null ? null : summary.length() > 300 ? summary.substring(0, 300) : summary)
                    .ip(ip).at(LocalDateTime.now()).build());
        } catch (RuntimeException e) {
            log.warn("Could not record audit event {} {} {}", action, entityType, entityId, e);
        }
    }

    private static HttpServletRequest currentRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a ? a.getRequest() : null;
    }

    /** letters, digits, spaces and . _ - only, at most 60 characters */
    static String clean(String v, String fallback) {
        if (v == null || v.isBlank()) return fallback;
        String s = v.replaceAll("[^A-Za-z0-9 ._-]", "").trim();
        if (s.isEmpty()) return fallback;
        return s.length() > 60 ? s.substring(0, 60) : s;
    }
}
