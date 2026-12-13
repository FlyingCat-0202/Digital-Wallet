package com.nexus.core.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

@Component
public class InternalAuthFilter extends OncePerRequestFilter {

    private final byte[] expectedTokenBytes;

    public InternalAuthFilter(@Value("${app.security.internal-token}") String expectedToken) {
        this.expectedTokenBytes = expectedToken.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return "/actuator/health".equals(path)
                || "/actuator/info".equals(path)
                || path.startsWith("/webhooks/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String requestId = request.getHeader(RequestContext.HEADER_REQUEST_ID);
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }
        request.setAttribute(RequestContext.ATTR_REQUEST_ID, requestId);

        String userIdHeader = request.getHeader(RequestContext.HEADER_USER_ID);
        if (userIdHeader != null && !userIdHeader.isBlank()) {
            request.setAttribute(RequestContext.ATTR_USER_ID, userIdHeader);
        }

        MDC.put("requestId", requestId);
        try {
            String providedToken = request.getHeader(RequestContext.HEADER_INTERNAL_TOKEN);
            if (!isTokenValid(providedToken)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getWriter().write(
                        "{\"error_code\":\"UNAUTHORIZED\",\"message\":\"Invalid or missing internal auth token\",\"request_id\":\""
                                + escapeJson(requestId) + "\"}"
                );
                return;
            }
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove("requestId");
        }
    }

    private boolean isTokenValid(String providedToken) {
        if (providedToken == null) {
            return false;
        }
        byte[] providedBytes = providedToken.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedTokenBytes, providedBytes);
    }

    private String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
