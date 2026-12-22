package com.studenthub.student_info_service.config;

import java.time.Duration;

/** "May this key make another request?" Behind an interface so a shared store (e.g. Redis) can replace memory later. */
public interface RateLimiter {

    /** @return 0 if allowed (and counted), otherwise the seconds until the next request would be allowed */
    long tryAcquire(String key, int limit, Duration window);
}
