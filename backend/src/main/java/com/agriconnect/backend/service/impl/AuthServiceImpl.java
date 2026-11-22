package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.RegisterConsumerRequest;
import com.agriconnect.backend.dto.RegisterFarmerRequest;
import com.agriconnect.backend.dto.RegistrationResponse;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.exception.DuplicateResourceException;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.AuthService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final FarmerProfileRepository farmerProfileRepository;
    private final ConsumerProfileRepository consumerProfileRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthServiceImpl(UserRepository userRepository,
                           FarmerProfileRepository farmerProfileRepository,
                           ConsumerProfileRepository consumerProfileRepository,
                           PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.farmerProfileRepository = farmerProfileRepository;
        this.consumerProfileRepository = consumerProfileRepository;
        this.passwordEncoder = passwordEncoder;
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