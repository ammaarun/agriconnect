package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.FarmerProfileResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.FarmerProfileMapper;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.service.AdminFarmerService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AdminFarmerServiceImpl implements AdminFarmerService {

    private static final int MAX_PAGE_SIZE = 100;

    private final FarmerProfileRepository farmerProfileRepository;
    private final FarmerProfileMapper mapper;

    public AdminFarmerServiceImpl(FarmerProfileRepository farmerProfileRepository,
                                  FarmerProfileMapper mapper) {
        this.farmerProfileRepository = farmerProfileRepository;
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<FarmerProfileResponse> list(ApprovalStatus status, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by("createdAt").descending());

        Page<FarmerProfile> result = (status == null)
                ? farmerProfileRepository.findAll(pageable)
                : farmerProfileRepository.findByApprovalStatus(status, pageable);

        return PageResponse.from(result.map(mapper::toResponse));
    }

    @Override
    @Transactional(readOnly = true)
    public FarmerProfileResponse get(UUID farmerId) {
        return mapper.toResponse(find(farmerId));
    }

    @Override
    @Transactional
    public FarmerProfileResponse approve(UUID farmerId) {
        FarmerProfile farmer = find(farmerId);
        if (farmer.getApprovalStatus() == ApprovalStatus.APPROVED) {
            throw new InvalidStateException("This farmer is already approved");
        }
        farmer.setApprovalStatus(ApprovalStatus.APPROVED);
        farmer.setRejectionReason(null);
        return mapper.toResponse(farmerProfileRepository.saveAndFlush(farmer));
    }

    @Override
    @Transactional
    public FarmerProfileResponse reject(UUID farmerId, String reason) {
        FarmerProfile farmer = find(farmerId);
        if (farmer.getApprovalStatus() == ApprovalStatus.REJECTED) {
            throw new InvalidStateException("This farmer is already rejected");
        }
        farmer.setApprovalStatus(ApprovalStatus.REJECTED);
        farmer.setRejectionReason(reason.trim());
        return mapper.toResponse(farmerProfileRepository.saveAndFlush(farmer));
    }

    private FarmerProfile find(UUID farmerId) {
        return farmerProfileRepository.findById(farmerId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer not found"));
    }
}