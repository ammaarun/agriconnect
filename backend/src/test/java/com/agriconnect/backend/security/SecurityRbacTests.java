package com.agriconnect.backend.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SecurityRbacTests {

    @Autowired
    private MockMvc mockMvc;

    private JwtRequestPostProcessor tokenFor(String role) {
        return jwt()
                .jwt(builder -> builder
                        .subject(UUID.randomUUID().toString())
                        .claim("email", role.toLowerCase() + "@test.com")
                        .claim("role", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void unauthenticatedRequestsToProtectedEndpointsReturn401() throws Exception {
        mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/consumer/cart")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/farmer/products")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/dashboard")).andExpect(status().isUnauthorized());
    }

    @Test
    void publicCatalogEndpointsRemainOpenWithoutToken() throws Exception {
        mockMvc.perform(get("/api/health")).andExpect(status().isOk());
        mockMvc.perform(head("/api/health")).andExpect(status().isOk());
        mockMvc.perform(get("/api/categories")).andExpect(status().isOk());
        mockMvc.perform(get("/api/products")).andExpect(status().isOk());
    }

    @Test
    void enforcesRoleIsolationAcrossConsumerFarmerAndAdminRoutes() throws Exception {
        JwtRequestPostProcessor consumer = tokenFor("CONSUMER");
        JwtRequestPostProcessor farmer = tokenFor("FARMER");
        JwtRequestPostProcessor admin = tokenFor("ADMIN");

        // Consumer blocked from farmer & admin routes
        mockMvc.perform(get("/api/farmer/products").with(consumer)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/dashboard").with(consumer)).andExpect(status().isForbidden());

        // Farmer blocked from consumer & admin routes
        mockMvc.perform(get("/api/consumer/cart").with(farmer)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/dashboard").with(farmer)).andExpect(status().isForbidden());

        // Admin blocked from consumer & farmer routes
        mockMvc.perform(get("/api/consumer/cart").with(admin)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/farmer/products").with(admin)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/dashboard").with(admin)).andExpect(status().isOk());
    }

    @Test
    void corsPreflightAllowsConfiguredOriginAndRejectsUnknownOrigin() throws Exception {
        mockMvc.perform(options("/api/products")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"));

        mockMvc.perform(options("/api/products")
                        .header(HttpHeaders.ORIGIN, "https://evil.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden());
    }
}
