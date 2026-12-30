package com.agriconnect.backend.controller;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.agriconnect.backend.config.RequestCorrelationFilter;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class HealthAndObservabilityTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void healthAndReadinessEndpointsRespondCleanlyForGetAndHead() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(header().exists("X-Request-Id"));

        mockMvc.perform(head("/api/health"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/health/ready"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.database").value("UP"));

        mockMvc.perform(head("/api/health/ready"))
                .andExpect(status().isOk());
    }

    @Test
    void readinessReturns503WithoutExposingInfrastructureDetailsWhenDbUnavailable() {
        JdbcTemplate failingJdbc = mock(JdbcTemplate.class);
        when(failingJdbc.queryForObject("SELECT 1", Integer.class))
                .thenThrow(new CannotGetJdbcConnectionException("jdbc:postgresql://secret-host:5432/neondb password=abc"));

        HealthController controller = new HealthController(
                failingJdbc, 10L, Clock.fixed(Instant.parse("2026-12-30T12:00:00Z"), ZoneOffset.UTC));
        ResponseEntity<Map<String, Object>> response = controller.readiness();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).containsEntry("status", "NOT_READY");
        assertThat(response.getBody()).containsEntry("database", "DOWN");
        assertThat(response.getBody().toString()).doesNotContain("jdbc:");
        assertThat(response.getBody().toString()).doesNotContain("secret-host");
    }

    @Test
    void correlationFilterValidatesIdsCleansMdcAndLogsSlowRequestsSafely() throws Exception {
        Logger filterLogger = (Logger) LoggerFactory.getLogger(RequestCorrelationFilter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        filterLogger.addAppender(appender);

        try {
            RequestCorrelationFilter filter = new RequestCorrelationFilter(5L);

            // Propagates valid correlation ID and clears MDC
            MockHttpServletRequest validReq = new MockHttpServletRequest("GET", "/api/products");
            validReq.setQueryString("token=secret123");
            validReq.addHeader("X-Request-Id", "req-abc_123.XYZ");
            MockHttpServletResponse validRes = new MockHttpServletResponse();
            FilterChain slowChain = (req, res) -> {
                assertThat(MDC.get("requestId")).isEqualTo("req-abc_123.XYZ");
                try {
                    Thread.sleep(15L);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            };
            filter.doFilter(validReq, validRes, slowChain);

            assertThat(validRes.getHeader("X-Request-Id")).isEqualTo("req-abc_123.XYZ");
            assertThat(MDC.get("requestId")).isNull();
            assertThat(appender.list)
                    .anySatisfy(ev -> {
                        assertThat(ev.getLevel()).isEqualTo(Level.WARN);
                        assertThat(ev.getFormattedMessage()).contains("req-abc_123.XYZ");
                        assertThat(ev.getFormattedMessage()).contains("/api/products");
                        assertThat(ev.getFormattedMessage()).doesNotContain("secret123");
                    });

            // Replaces invalid and overly long request IDs safely
            MockHttpServletRequest invalidReq = new MockHttpServletRequest("GET", "/api/health");
            invalidReq.addHeader("X-Request-Id", "bad id with spaces & <script> " + "x".repeat(80));
            MockHttpServletResponse invalidRes = new MockHttpServletResponse();
            filter.doFilter(invalidReq, invalidRes, (req, res) -> {});

            String generated = invalidRes.getHeader("X-Request-Id");
            assertThat(generated).isNotBlank().hasSizeLessThanOrEqualTo(64);
            assertThat(generated).matches("^[a-zA-Z0-9._-]{1,64}$");
            assertThat(MDC.get("requestId")).isNull();
        } finally {
            filterLogger.detachAppender(appender);
        }
    }
}
