package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.ChangePasswordRequest;
import com.agriconnect.backend.dto.ChangePasswordResponse;
import com.agriconnect.backend.dto.LoginRequest;
import com.agriconnect.backend.dto.LoginResponse;
import com.agriconnect.backend.dto.RegisterConsumerRequest;
import com.agriconnect.backend.dto.RegisterFarmerRequest;
import com.agriconnect.backend.dto.RegistrationResponse;

import java.util.UUID;

public interface AuthService {

    RegistrationResponse registerConsumer(RegisterConsumerRequest request);

    RegistrationResponse registerFarmer(RegisterFarmerRequest request);

    LoginResponse login(LoginRequest request);

    ChangePasswordResponse changePassword(UUID userId, ChangePasswordRequest request);
}