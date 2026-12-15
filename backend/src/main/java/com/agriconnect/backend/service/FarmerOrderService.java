package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.FarmerOrderResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.UpdateFarmerOrderStatusRequest;
import com.agriconnect.backend.enums.FarmerOrderStatus;

import java.util.UUID;

public interface FarmerOrderService {

    PageResponse<FarmerOrderResponse> listMyOrders(UUID userId, FarmerOrderStatus status,
                                                   int page, int size, String sortBy, String sortDir);

    FarmerOrderResponse getMyOrder(UUID userId, UUID farmerOrderId);

    FarmerOrderResponse updateStatus(UUID userId, UUID farmerOrderId, UpdateFarmerOrderStatusRequest request);
}
