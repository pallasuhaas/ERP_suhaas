package com.studenthub.notification_service.analytics;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** What one service found, plus facts the student-service needs for checks that span services. */
public record ServiceExceptions(String source, LocalDateTime asOf, List<ExceptionItem> items, Map<String, Object> facts) {}
