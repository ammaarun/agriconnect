package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.AdminUserResponse;
import com.agriconnect.backend.dto.OrderSummaryResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.PaymentResponse;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentStatus;
import com.agriconnect.backend.enums.Role;

import java.util.UUID;

public interface AdminMonitoringService {

    PageResponse<AdminUserResponse> listUsers(Role role, AccountStatus status, int page, int size);

    AdminUserResponse updateUserStatus(UUID targetUserId, AccountStatus status);

    PageResponse<OrderSummaryResponse> listOrders(OrderStatus status, int page, int size);

    PageResponse<PaymentResponse> listPayments(PaymentStatus status, int page, int size);
}
