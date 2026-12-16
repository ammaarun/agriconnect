package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.ComplaintResponse;
import com.agriconnect.backend.entity.Complaint;
import org.springframework.stereotype.Component;

@Component
public class ComplaintMapper {

    public ComplaintResponse toResponse(Complaint complaint) {
        return new ComplaintResponse(
                complaint.getId(),
                complaint.getUser().getId(),
                complaint.getUser().getFullName(),
                complaint.getOrder() != null ? complaint.getOrder().getId() : null,
                complaint.getOrder() != null ? complaint.getOrder().getOrderNumber() : null,
                complaint.getSubject(),
                complaint.getDescription(),
                complaint.getStatus(),
                complaint.getAdminResponse(),
                complaint.getResolvedBy() != null ? complaint.getResolvedBy().getFullName() : null,
                complaint.getResolvedAt(),
                complaint.getCreatedAt());
    }
}
