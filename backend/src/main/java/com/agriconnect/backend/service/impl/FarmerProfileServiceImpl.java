package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.FarmerProfileResponse;
import com.agriconnect.backend.dto.UpdateFarmerProfileRequest;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.FarmerProfileMapper;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.service.FarmerProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class FarmerProfileServiceImpl implements FarmerProfileService {

    private final FarmerProfileRepository farmerProfileRepository;
    private final FarmerProfileMapper mapper;

    public FarmerProfileServiceImpl(FarmerProfileRepository farmerProfileRepository,
                                    FarmerProfileMapper mapper) {
        this.farmerProfileRepository = farmerProfileRepository;
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public FarmerProfileResponse getMyProfile(UUID userId) {
        return mapper.toResponse(findByUserId(userId));
    }

    @Override
    @Transactional
    public FarmerProfileResponse updateMyProfile(UUID userId, UpdateFarmerProfileRequest request) {
        FarmerProfile profile = findByUserId(userId);
        User user = profile.getUser();

        user.setFullName(request.fullName().trim());
        user.setPhone(request.phone());

        profile.setFarmName(request.farmName().trim());
        profile.setFarmDescription(request.farmDescription());
        profile.setAddressLine(request.addressLine());
        profile.setCity(request.city().trim());
        profile.setDistrict(request.district());
        profile.setState(request.state().trim());
        profile.setPincode(request.pincode());
        profile.setLatitude(request.latitude());
        profile.setLongitude(request.longitude());

        // A rejected farmer who fixes their details goes back into the review queue
        if (profile.getApprovalStatus() == ApprovalStatus.REJECTED) {
            profile.setApprovalStatus(ApprovalStatus.PENDING);
            profile.setRejectionReason(null);
        }

        return mapper.toResponse(farmerProfileRepository.saveAndFlush(profile));
    }

    private FarmerProfile findByUserId(UUID userId) {
        return farmerProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
    }
}