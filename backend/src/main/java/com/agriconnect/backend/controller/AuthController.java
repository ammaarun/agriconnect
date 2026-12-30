package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.LoginRequest;
import com.agriconnect.backend.dto.LoginResponse;
import com.agriconnect.backend.dto.RegisterConsumerRequest;
import com.agriconnect.backend.dto.RegisterFarmerRequest;
import com.agriconnect.backend.dto.RegistrationResponse;
import com.agriconnect.backend.service.AuthService;
import com.agriconnect.backend.util.InMemoryUserRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
    private final InMemoryUserRateLimiter rateLimiter;
    private final int loginLimitPerWindow;
    private final int registerLimitPerWindow;
    private final long windowSeconds;

    public AuthController(AuthService authService) {
        this(authService, null, 20, 10, 60L);
    }

    @Autowired
    public AuthController(
            AuthService authService,
            InMemoryUserRateLimiter rateLimiter,
            @Value("${app.security.rate-limit.auth-login-per-minute:20}") int loginLimitPerWindow,
            @Value("${app.security.rate-limit.auth-register-per-minute:10}") int registerLimitPerWindow,
            @Value("${app.security.rate-limit.window-seconds:60}") long windowSeconds) {
        this.authService = authService;
        this.rateLimiter = rateLimiter;
        this.loginLimitPerWindow = Math.max(1, loginLimitPerWindow);
        this.registerLimitPerWindow = Math.max(1, registerLimitPerWindow);
        this.windowSeconds = Math.max(1L, windowSeconds);
    }

    @PostMapping("/register/consumer")
    public ResponseEntity<RegistrationResponse> registerConsumer(
            @Valid @RequestBody RegisterConsumerRequest request,
            HttpServletRequest httpRequest) {
        checkIpLimit(httpRequest, "auth-register", registerLimitPerWindow);
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.registerConsumer(request));
    }

    @PostMapping("/register/farmer")
    public ResponseEntity<RegistrationResponse> registerFarmer(
            @Valid @RequestBody RegisterFarmerRequest request,
            HttpServletRequest httpRequest) {
        checkIpLimit(httpRequest, "auth-register", registerLimitPerWindow);
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.registerFarmer(request));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        checkIpLimit(httpRequest, "auth-login", loginLimitPerWindow);
        return ResponseEntity.ok(authService.login(request));
    }

    private void checkIpLimit(HttpServletRequest httpRequest, String scope, int limit) {
        if (rateLimiter == null) {
            return;
        }
        // Rely strictly on Spring/container remoteAddr (processed only by trusted proxy config), never raw X-Forwarded-For
        String clientIp = httpRequest != null ? httpRequest.getRemoteAddr() : "unknown";
        rateLimiter.checkAllowed(clientIp, scope, limit, windowSeconds);
    }
}