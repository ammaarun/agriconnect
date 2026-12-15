package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.AdjustStockRequest;
import com.agriconnect.backend.dto.CreateProductRequest;
import com.agriconnect.backend.dto.InventoryTransactionResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ProductResponse;
import com.agriconnect.backend.dto.UpdateProductRequest;
import com.agriconnect.backend.enums.ApprovalStatus;

import java.util.UUID;

public interface FarmerProductService {

    ProductResponse create(UUID userId, CreateProductRequest request);

    PageResponse<ProductResponse> listMyProducts(UUID userId, ApprovalStatus status, Boolean active,
                                                 int page, int size, String sortBy, String sortDir);

    ProductResponse getMyProduct(UUID userId, UUID productId);

    ProductResponse update(UUID userId, UUID productId, UpdateProductRequest request);

    ProductResponse softDelete(UUID userId, UUID productId);

    ProductResponse adjustStock(UUID userId, UUID productId, AdjustStockRequest request);

    PageResponse<InventoryTransactionResponse> listInventoryHistory(UUID userId, UUID productId,
                                                                    int page, int size);
}
