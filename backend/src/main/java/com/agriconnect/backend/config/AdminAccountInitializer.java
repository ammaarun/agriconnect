package com.agriconnect.backend.config;

import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;

// Creates the first admin account at startup, using settings that are NOT in the code.
@Component
public class AdminAccountInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminAccountInitializer.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;
    private final String fullName;

    public AdminAccountInitializer(UserRepository userRepository,
                                   PasswordEncoder passwordEncoder,
                                   @Value("${app.admin.email:}") String email,
                                   @Value("${app.admin.password:}") String password,
                                   @Value("${app.admin.full-name:Platform Admin}") String fullName) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.email = email;
        this.password = password;
        this.fullName = fullName;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) {
            log.info("No admin settings found (app.admin.email / app.admin.password). Skipping admin creation.");
            return;
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmail(normalizedEmail)) {
            log.info("An account with the admin email already exists. Nothing to do.");
            return;
        }

        if (!password.matches("^(?=.*[A-Za-z])(?=.*\\d).{10,72}$")) {
            log.warn("Admin password rejected: use 10-72 characters with at least one letter and one digit. "
                    + "Admin account was NOT created.");
            return;
        }

        User admin = new User();
        admin.setEmail(normalizedEmail);
        admin.setPasswordHash(passwordEncoder.encode(password));
        admin.setFullName(fullName.trim());
        admin.setRole(Role.ADMIN);
        userRepository.save(admin);

        log.info("Admin account created for {}", normalizedEmail);
    }
}