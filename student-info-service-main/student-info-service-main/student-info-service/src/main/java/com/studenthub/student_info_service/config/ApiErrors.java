package com.studenthub.student_info_service.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.time.Instant;

/** Writes the same {timestamp,status,error,message,path} body as GlobalExceptionHandler, for filters. */
final class ApiErrors {

    private ApiErrors() {}

    static void write(HttpServletResponse res, HttpServletRequest req, int status, String message) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.setCharacterEncoding("UTF-8");
        String reason = switch (status) { case 413 -> "Payload Too Large"; case 429 -> "Too Many Requests"; default -> "Error"; };
        res.getWriter().write("{\"timestamp\":\"" + Instant.now() + "\",\"status\":" + status + ",\"error\":\"" + reason
                + "\",\"message\":\"" + message.replace("\"", "'") + "\",\"path\":\"" + req.getRequestURI().replace("\"", "") + "\"}");
    }
}
