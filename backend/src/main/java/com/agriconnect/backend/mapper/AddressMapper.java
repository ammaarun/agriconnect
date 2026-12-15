package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.AddressResponse;
import com.agriconnect.backend.entity.Address;
import com.agriconnect.backend.service.DeliveryPricingService;
import org.springframework.stereotype.Component;

@Component
public class AddressMapper {

    private final DeliveryPricingService deliveryPricingService;

    public AddressMapper(DeliveryPricingService deliveryPricingService) {
        this.deliveryPricingService = deliveryPricingService;
    }

    public AddressResponse toResponse(Address address) {
        return new AddressResponse(
                address.getId(),
                address.getLabel(),
                address.getRecipientName(),
                address.getPhone(),
                address.getAddressLine1(),
                address.getAddressLine2(),
                address.getCity(),
                address.getDistrict(),
                address.getState(),
                address.getPincode(),
                address.isDefaultAddress(),
                deliveryPricingService.isServiceable(address.getPincode()),
                address.getCreatedAt(),
                address.getUpdatedAt());
    }
}
