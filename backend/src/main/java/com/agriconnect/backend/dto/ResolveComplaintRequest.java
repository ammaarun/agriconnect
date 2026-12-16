package com.agriconnect.backend.dto;

import com.agriconnect.backend.enums.ComplaintStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ResolveComplaintRequest(

        @NotNull(message = "Complaint status is required")
        ComplaintStatus status,

        @NotBlank(message = "Admin response is required")
        @Size(max = 1000, message = "Admin response must be at most 1000 characters")
        String adminResponse
) {
}
