package com.agriconnect.backend.dto;

public record ShippingAddressSnapshot(
        String name,
        String phone,
        String addressLine1,
        String addressLine2,
        String city,
        String district,
        String state,
        String pincode
) {
}
