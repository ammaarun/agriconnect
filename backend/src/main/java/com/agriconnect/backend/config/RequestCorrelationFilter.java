package com.agriconnect.backend.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Validates or generates a safe X-Request-Id header, binds it to SLF4J MDC,
 * logs requests exceeding the slow-request threshold without sensitive payloads,
 * and cleans up MDC on completion.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestCorrelationFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";
    private static final int MAX_REQUEST_ID_LENGTH = 64;
    private static final Pattern VALID_REQUEST_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{1,64}$");

    private static final Logger log = LoggerFactory.getLogger(RequestCorrelationFilter.class);

    private final long slowRequestThresholdMs;

    @Autowired
    public RequestCorrelationFilter(
            @Value("${app.observability.slow-request-threshold-ms:1500}") long slowRequestThresholdMs) {
        this.slowRequestThresholdMs = Math.max(1L, slowRequestThresholdMs);
    }

    public static String resolveSafeRequestId(String supplied) {
        if (supplied == null) {
            return UUID.randomUUID().toString();
        }
        String trimmed = supplied.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_REQUEST_ID_LENGTH
                || !VALID_REQUEST_ID_PATTERN.matcher(trimmed).matches()) {
            return UUID.randomUUID().toString();
        }
        return trimmed;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String requestId = resolveSafeRequestId(request.getHeader(REQUEST_ID_HEADER));
        MDC.put(MDC_KEY, requestId);
        response.setHeader(REQUEST_ID_HEADER, requestId);

        long startNanos = System.nanoTime();
        try {
            filterChain.doFilter(request, response);
        } finally {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            if (durationMs >= slowRequestThresholdMs) {
                log.warn("Slow request detected: requestId={}, method={}, path={}, status={}, durationMs={}",
                        requestId,
                        request.getMethod(),
                        request.getRequestURI(),
                        response.getStatus(),
                        durationMs);
            }
            MDC.remove(MDC_KEY);
        }
    }
}
