package com.studenthub.student_info_service.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

/**
 * Limits requests to the public (no-login) endpoints, /api/public/**, per client IP: app.rate-limit.public-requests
 * per app.rate-limit.public-window. Over the limit: 429 with Retry-After. Only these endpoints are meant to be
 * reachable by anyone; every other /api endpoint will sit behind the login when it arrives.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter limiter;
    private final int limit;
    private final Duration window;
    private final boolean trustForwardedFor;

    public RateLimitFilter(RateLimiter limiter,
                           @Value("${app.rate-limit.public-requests:30}") int limit,
                           @Value("${app.rate-limit.public-window:PT10M}") Duration window,
                           @Value("${app.rate-limit.trust-forwarded-for:false}") boolean trustForwardedFor) {
        this.limiter = limiter;
        this.limit = limit;
        this.window = window;
        this.trustForwardedFor = trustForwardedFor;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/public/") || "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        long wait = limiter.tryAcquire("public|" + clientIp(req), limit, window);
        if (wait > 0) {
            res.setHeader("Retry-After", String.valueOf(wait));
            ApiErrors.write(res, req, 429, "Too many requests. Please try again in " + (wait >= 60 ? (wait + 59) / 60 + " minutes" : wait + " seconds") + ".");
            return;
        }
        chain.doFilter(req, res);
    }

    /** X-Forwarded-For is only believed when a trusted proxy sets it (app.rate-limit.trust-forwarded-for=true). */
    private String clientIp(HttpServletRequest req) {
        if (trustForwardedFor) {
            String xff = req.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}
