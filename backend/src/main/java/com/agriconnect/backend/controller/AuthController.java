package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.LoginRequest;
import com.agriconnect.backend.dto.LoginResponse;
import com.agriconnect.backend.dto.RegisterConsumerRequest;
import com.agriconnect.backend.dto.RegisterFarmerRequest;
import com.agriconnect.backend.dto.RegistrationResponse;
import com.agriconnect.backend.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register/consumer")
    public ResponseEntity<RegistrationResponse> registerConsumer(
            @Valid @RequestBody RegisterConsumerRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.registerConsumer(request));
    }

    @PostMapping("/register/farmer")
    public ResponseEntity<RegistrationResponse> registerFarmer(
            @Valid @RequestBody RegisterFarmerRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.registerFarmer(request));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }
}