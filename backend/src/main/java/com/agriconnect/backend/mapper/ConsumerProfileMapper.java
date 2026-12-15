package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.ConsumerProfileResponse;
import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.User;
import org.springframework.stereotype.Component;

@Component
public class ConsumerProfileMapper {

    public ConsumerProfileResponse toResponse(ConsumerProfile profile) {
        User user = profile.getUser();
        return new ConsumerProfileResponse(
                profile.getId(),
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                profile.getCreatedAt(),
                profile.getUpdatedAt());
    }
}
