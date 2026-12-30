package com.agriconnect.backend.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    private static final Logger log = LoggerFactory.getLogger(HealthController.class);

    private record CachedReadiness(boolean ready, Instant expiresAt) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final long readinessCacheSeconds;
    private final Clock clock;
    private final AtomicReference<CachedReadiness> cachedReadiness = new AtomicReference<>();

    public HealthController() {
        this(null, 10L, Clock.systemUTC());
    }

    @Autowired
    public HealthController(
            JdbcTemplate jdbcTemplate,
            @Value("${app.health.readiness-cache-seconds:10}") long readinessCacheSeconds) {
        this(jdbcTemplate, readinessCacheSeconds, Clock.systemUTC());
    }

    public HealthController(JdbcTemplate jdbcTemplate, long readinessCacheSeconds, Clock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.readinessCacheSeconds = Math.max(0L, readinessCacheSeconds);
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @GetMapping
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "service", "agriconnect-backend",
                "timestamp", Instant.now(clock).toString());
    }

    @GetMapping("/ready")
    public ResponseEntity<Map<String, Object>> readiness() {
        boolean ready = checkDatabaseReady();
        HttpStatus status = ready ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE;
        Map<String, Object> body = Map.of(
                "status", ready ? "READY" : "NOT_READY",
                "service", "agriconnect-backend",
                "database", ready ? "UP" : "DOWN",
                "timestamp", Instant.now(clock).toString());
        return ResponseEntity.status(status).body(body);
    }

    private boolean checkDatabaseReady() {
        if (jdbcTemplate == null) {
            return false;
        }
        Instant now = Instant.now(clock);
        CachedReadiness current = cachedReadiness.get();
        if (current != null && current.expiresAt().isAfter(now)) {
            return current.ready();
        }
        boolean dbOk = false;
        try {
            Integer result = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            dbOk = result != null && result == 1;
        } catch (Exception ex) {
            log.warn("Database readiness check failed ({})", ex.getClass().getSimpleName());
        }
        if (readinessCacheSeconds > 0) {
            cachedReadiness.set(new CachedReadiness(dbOk, now.plusSeconds(readinessCacheSeconds)));
        }
        return dbOk;
    }
}
