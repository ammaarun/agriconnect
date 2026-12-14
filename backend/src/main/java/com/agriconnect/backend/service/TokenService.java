package com.agriconnect.backend.service;

import com.agriconnect.backend.entity.User;

public interface TokenService {

    String generateToken(User user);

    long getExpirationSeconds();
}