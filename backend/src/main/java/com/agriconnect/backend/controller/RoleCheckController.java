package com.agriconnect.backend.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

// TEMPORARY: used only to test role-based access. Delete in Phase 5.
@RestController
@RequestMapping("/api")
public class RoleCheckController {

    @GetMapping("/farmer/ping")
    public Map<String, String> farmerPing() {
        return Map.of("message", "Hello farmer area");
    }

    @GetMapping("/consumer/ping")
    public Map<String, String> consumerPing() {
        return Map.of("message", "Hello consumer area");
    }

    @GetMapping("/admin/ping")
    public Map<String, String> adminPing() {
        return Map.of("message", "Hello admin area");
    }
}