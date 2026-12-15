package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.ChangePasswordRequest;
import com.agriconnect.backend.dto.ConsumerProfileResponse;
import com.agriconnect.backend.dto.MessageResponse;
import com.agriconnect.backend.dto.UpdateConsumerProfileRequest;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.ConsumerProfileMapper;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.ConsumerProfileService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ConsumerProfileServiceImpl implements ConsumerProfileService {

    private final ConsumerProfileRepository consumerProfileRepository;
    private final UserRepository userRepository;
    private final ConsumerProfileMapper mapper;
    private final PasswordEncoder passwordEncoder;

    public ConsumerProfileServiceImpl(ConsumerProfileRepository consumerProfileRepository,
                                      UserRepository userRepository,
                                      ConsumerProfileMapper mapper,
                                      PasswordEncoder passwordEncoder) {
        this.consumerProfileRepository = consumerProfileRepository;
        this.userRepository = userRepository;
        this.mapper = mapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional(readOnly = true)
    public ConsumerProfileResponse getMyProfile(UUID userId) {
        return mapper.toResponse(findByUserId(userId));
    }

    @Override
    @Transactional
    public ConsumerProfileResponse updateMyProfile(UUID userId, UpdateConsumerProfileRequest request) {
        ConsumerProfile profile = findByUserId(userId);
        User user = profile.getUser();

        user.setFullName(request.fullName().trim());
        user.setPhone(request.phone());
        userRepository.saveAndFlush(user);

        return mapper.toResponse(profile);
    }

    @Override
    @Transactional
    public MessageResponse changePassword(UUID userId, ChangePasswordRequest request) {
        ConsumerProfile profile = findByUserId(userId);
        User user = profile.getUser();

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("Current password is incorrect");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BadRequestException("New password must be different from your current password");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.saveAndFlush(user);

        return new MessageResponse("Password updated successfully");
    }

    private ConsumerProfile findByUserId(UUID userId) {
        return consumerProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Consumer profile not found"));
    }
}
