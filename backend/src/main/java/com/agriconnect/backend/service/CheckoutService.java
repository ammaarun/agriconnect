package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.CheckoutPreviewRequest;
import com.agriconnect.backend.dto.CheckoutPreviewResponse;

import java.util.UUID;

public interface CheckoutService {

    CheckoutPreviewResponse preview(UUID userId, CheckoutPreviewRequest request, String idempotencyKey);
}
