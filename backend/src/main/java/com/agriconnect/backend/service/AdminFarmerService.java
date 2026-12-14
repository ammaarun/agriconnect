package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.FarmerProfileResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.enums.ApprovalStatus;

import java.util.UUID;

public interface AdminFarmerService {

    PageResponse<FarmerProfileResponse> list(ApprovalStatus status, int page, int size);

    FarmerProfileResponse get(UUID farmerId);

    FarmerProfileResponse approve(UUID farmerId);

    FarmerProfileResponse reject(UUID farmerId, String reason);
}