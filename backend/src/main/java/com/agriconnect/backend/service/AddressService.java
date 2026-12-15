package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.AddressResponse;
import com.agriconnect.backend.dto.SaveAddressRequest;

import java.util.List;
import java.util.UUID;

public interface AddressService {

    List<AddressResponse> listMyAddresses(UUID userId);

    AddressResponse getMyAddress(UUID userId, UUID addressId);

    AddressResponse create(UUID userId, SaveAddressRequest request);

    AddressResponse update(UUID userId, UUID addressId, SaveAddressRequest request);

    AddressResponse setDefault(UUID userId, UUID addressId);

    void delete(UUID userId, UUID addressId);
}
