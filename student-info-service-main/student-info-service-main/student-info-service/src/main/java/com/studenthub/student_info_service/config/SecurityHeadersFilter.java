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

/**
 * Baseline protection on every /api response: no MIME sniffing, no framing, no referrer, no caching of API data.
 * Also refuses JSON/form bodies over app.security.max-body-bytes (uploads have their own 20 MB multipart limit).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class SecurityHeadersFilter extends OncePerRequestFilter {

    private final long maxBodyBytes;

    public SecurityHeadersFilter(@Value("${app.security.max-body-bytes:1048576}") long maxBodyBytes) {
        this.maxBodyBytes = maxBodyBytes;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("X-Frame-Options", "DENY");
        res.setHeader("Referrer-Policy", "no-referrer");
        res.setHeader("Cache-Control", "no-store");
        res.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
        String type = req.getContentType() == null ? "" : req.getContentType().toLowerCase();
        if (!type.startsWith("multipart/") && req.getContentLengthLong() > maxBodyBytes) {
            ApiErrors.write(res, req, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "The request is too large.");
            return;
        }
        chain.doFilter(req, res);
    }
}
