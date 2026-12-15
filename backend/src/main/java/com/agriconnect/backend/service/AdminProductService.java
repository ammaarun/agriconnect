package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ProductResponse;
import com.agriconnect.backend.enums.ApprovalStatus;

import java.util.UUID;

public interface AdminProductService {

    PageResponse<ProductResponse> list(ApprovalStatus status, Boolean active,
                                       int page, int size, String sortBy, String sortDir);

    ProductResponse get(UUID productId);

    ProductResponse approve(UUID productId, boolean organicVerified);

    ProductResponse reject(UUID productId, String reason);
}
