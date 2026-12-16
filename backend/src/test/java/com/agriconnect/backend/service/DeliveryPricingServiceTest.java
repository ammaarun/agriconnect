package com.agriconnect.backend.service;

import com.agriconnect.backend.entity.Address;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeliveryPricingServiceTest {

    private final DeliveryPricingService pricingService = new DeliveryPricingService("9, 0");

    @Test
    void serviceabilityChecksFormatAndBlockedPrefixes() {
        assertThat(pricingService.isServiceable("560001")).isTrue();
        assertThat(pricingService.isServiceable(" 400001 ")).isTrue();
        assertThat(pricingService.isServiceable("900001")).isFalse();
        assertThat(pricingService.isServiceable("12345")).isFalse();
        assertThat(pricingService.isServiceable(null)).isFalse();
    }

    @Test
    void assertServiceableThrowsForUnserviceableAddress() {
        Address address = new Address();
        address.setPincode("910001");

        assertThatThrownBy(() -> pricingService.assertServiceable(address))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("910001");
    }

    @Test
    void calculatesSameStateInterStateAndFreeThresholdFees() {
        FarmerProfile farmer = new FarmerProfile();
        farmer.setState("Karnataka");

        Address sameState = new Address();
        sameState.setState("karnataka");

        Address otherState = new Address();
        otherState.setState("Maharashtra");

        assertThat(pricingService.calculateFarmerDeliveryCharge(farmer, sameState, new BigDecimal("250.00")))
                .isEqualByComparingTo("40.00");
        assertThat(pricingService.calculateFarmerDeliveryCharge(farmer, otherState, new BigDecimal("250.00")))
                .isEqualByComparingTo("80.00");
        assertThat(pricingService.calculateFarmerDeliveryCharge(farmer, otherState, new BigDecimal("500.00")))
                .isEqualByComparingTo("0.00");
    }

    @Test
    void validatesIdempotencyKeyFormat() {
        assertThat(pricingService.validateIdempotencyKey("  checkout-key_2026.01  "))
                .isEqualTo("checkout-key_2026.01");

        assertThatThrownBy(() -> pricingService.validateIdempotencyKey(" "))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> pricingService.validateIdempotencyKey("short"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> pricingService.validateIdempotencyKey("bad key with spaces!"))
                .isInstanceOf(BadRequestException.class);
    }
}
