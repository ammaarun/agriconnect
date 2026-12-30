package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.ChangePasswordRequest;
import com.agriconnect.backend.dto.ChangePasswordResponse;
import com.agriconnect.backend.dto.LoginRequest;
import com.agriconnect.backend.dto.LoginResponse;
import com.agriconnect.backend.dto.RegisterConsumerRequest;
import com.agriconnect.backend.dto.RegisterFarmerRequest;
import com.agriconnect.backend.dto.RegistrationResponse;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.exception.AccountBlockedException;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.DuplicateResourceException;
import com.agriconnect.backend.exception.InvalidCredentialsException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.AuthService;
import com.agriconnect.backend.service.TokenService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

@Service
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final FarmerProfileRepository farmerProfileRepository;
    private final ConsumerProfileRepository consumerProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    // A valid BCrypt hash used when the email is unknown, so that "unknown email"
    // and "wrong password" take about the same time to answer.
    private final String dummyHash;

    public AuthServiceImpl(UserRepository userRepository,
                           FarmerProfileRepository farmerProfileRepository,
                           ConsumerProfileRepository consumerProfileRepository,
                           PasswordEncoder passwordEncoder,
                           TokenService tokenService) {
        this.userRepository = userRepository;
        this.farmerProfileRepository = farmerProfileRepository;
        this.consumerProfileRepository = consumerProfileRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.dummyHash = passwordEncoder.encode("not-a-real-password");
    }

    @Override
    @Transactional
    public RegistrationResponse registerConsumer(RegisterConsumerRequest request) {
        User user = createUser(request.fullName(), request.email(), request.password(),
                request.phone(), Role.CONSUMER);

        ConsumerProfile profile = new ConsumerProfile();
        profile.setUser(user);
        consumerProfileRepository.save(profile);

        return new RegistrationResponse(user.getId(), user.getEmail(), user.getFullName(),
                user.getRole(), "Registration successful. You can now log in.");
    }

    @Override
    @Transactional
    public RegistrationResponse registerFarmer(RegisterFarmerRequest request) {
        User user = createUser(request.fullName(), request.email(), request.password(),
                request.phone(), Role.FARMER);

        FarmerProfile profile = new FarmerProfile();
        profile.setUser(user);
        profile.setFarmName(request.farmName().trim());
        profile.setFarmDescription(request.farmDescription());
        profile.setAddressLine(request.addressLine());
        profile.setCity(request.city().trim());
        profile.setDistrict(request.district());
        profile.setState(request.state().trim());
        profile.setPincode(request.pincode());
        // approvalStatus stays PENDING (the default) until an admin approves the farmer
        farmerProfileRepository.save(profile);

        return new RegistrationResponse(user.getId(), user.getEmail(), user.getFullName(),
                user.getRole(),
                "Registration successful. An admin will review your farm before you can publish products.");
    }

    @Override
    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        User user = userRepository.findByEmail(email).orElse(null);

        // Always run one BCrypt comparison, even for unknown emails
        String hashToCheck = (user != null) ? user.getPasswordHash() : dummyHash;
        boolean passwordMatches = passwordEncoder.matches(request.password(), hashToCheck);

        // Same message for "no such user" and "wrong password" so attackers can't find valid emails
        if (user == null || !passwordMatches) {
            throw new InvalidCredentialsException("Invalid email or password");
        }

        // Checked only after the password is correct
        if (user.getStatus() == AccountStatus.BLOCKED) {
            throw new AccountBlockedException("This account has been blocked. Please contact support.");
        }

        String token = tokenService.generateToken(user);

        return new LoginResponse(token, "Bearer", tokenService.getExpirationSeconds(),
                user.getId(), user.getEmail(), user.getFullName(), user.getRole());
    }

    @Override
    @Transactional
    public ChangePasswordResponse changePassword(UUID userId, ChangePasswordRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));

        if (user.getStatus() == AccountStatus.BLOCKED) {
            throw new AccountBlockedException("This account has been blocked. Please contact support.");
        }

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("Current password is incorrect");
        }

        if (request.newPassword().equals(request.currentPassword())
                || passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BadRequestException("New password must be different from current password");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.saveAndFlush(user);

        return new ChangePasswordResponse(
                "Password updated successfully. Please sign in again on other devices; existing stateless tokens expire within 60 minutes.",
                true);
    }

    private User createUser(String fullName, String email, String rawPassword,
                            String phone, Role role) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new DuplicateResourceException("An account with this email already exists");
        }

        User user = new User();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setFullName(fullName.trim());
        user.setPhone(phone);
        user.setRole(role);
        return userRepository.save(user);
    }
}