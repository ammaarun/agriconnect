package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.LoginRequest;
import com.agriconnect.backend.dto.LoginResponse;
import com.agriconnect.backend.dto.RegisterConsumerRequest;
import com.agriconnect.backend.dto.RegisterFarmerRequest;
import com.agriconnect.backend.dto.RegistrationResponse;

public interface AuthService {

    RegistrationResponse registerConsumer(RegisterConsumerRequest request);

    RegistrationResponse registerFarmer(RegisterFarmerRequest request);

    LoginResponse login(LoginRequest request);
}