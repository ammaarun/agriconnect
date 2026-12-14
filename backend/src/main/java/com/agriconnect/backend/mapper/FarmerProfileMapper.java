package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.FarmerProfileResponse;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.User;
import org.springframework.stereotype.Component;

@Component
public class FarmerProfileMapper {

    public FarmerProfileResponse toResponse(FarmerProfile farmer) {
        User user = farmer.getUser();
        return new FarmerProfileResponse(
                farmer.getId(),
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                farmer.getFarmName(),
                farmer.getFarmDescription(),
                farmer.getAddressLine(),
                farmer.getCity(),
                farmer.getDistrict(),
                farmer.getState(),
                farmer.getPincode(),
                farmer.getLatitude(),
                farmer.getLongitude(),
                farmer.getApprovalStatus(),
                farmer.getRejectionReason(),
                farmer.getCreatedAt(),
                farmer.getUpdatedAt());
    }
}