package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.ComplaintResponse;
import com.agriconnect.backend.dto.CreateComplaintRequest;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ResolveComplaintRequest;
import com.agriconnect.backend.enums.ComplaintStatus;

import java.util.UUID;

public interface ComplaintService {

    ComplaintResponse create(UUID userId, CreateComplaintRequest request);

    PageResponse<ComplaintResponse> listMyComplaints(UUID userId, int page, int size);

    PageResponse<ComplaintResponse> listAdminComplaints(ComplaintStatus status, int page, int size);

    ComplaintResponse resolve(UUID adminUserId, UUID complaintId, ResolveComplaintRequest request);
}
