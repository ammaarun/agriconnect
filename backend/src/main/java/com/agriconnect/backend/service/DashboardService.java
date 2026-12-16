package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.AdminDashboardResponse;
import com.agriconnect.backend.dto.ConsumerDashboardResponse;
import com.agriconnect.backend.dto.FarmerDashboardResponse;

import java.util.UUID;

public interface DashboardService {

    FarmerDashboardResponse getFarmerDashboard(UUID userId);

    ConsumerDashboardResponse getConsumerDashboard(UUID userId);

    AdminDashboardResponse getAdminDashboard();
}
