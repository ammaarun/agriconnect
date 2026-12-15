package com.agriconnect.backend.service;

import com.agriconnect.backend.entity.Address;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.exception.BadRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class DeliveryPricingService {

    private static final BigDecimal FREE_DELIVERY_THRESHOLD = new BigDecimal("500.00");
    private static final BigDecimal SAME_STATE_FEE = new BigDecimal("40.00");
    private static final BigDecimal INTER_STATE_FEE = new BigDecimal("80.00");
    private static final Pattern VALID_PINCODE = Pattern.compile("^[1-9][0-9]{5}$");
    private static final Pattern VALID_IDEMPOTENCY_KEY = Pattern.compile("^[A-Za-z0-9._-]{8,100}$");

    private final List<String> unserviceablePrefixes;

    public DeliveryPricingService(
            @Value("${app.delivery.unserviceable-pincode-prefixes:9}") String unserviceablePrefixes) {
        this.unserviceablePrefixes = Arrays.stream(unserviceablePrefixes.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public boolean isServiceable(String pincode) {
        if (pincode == null || !VALID_PINCODE.matcher(pincode.trim()).matches()) {
            return false;
        }
        String normalized = pincode.trim();
        for (String prefix : unserviceablePrefixes) {
            if (normalized.startsWith(prefix)) {
                return false;
            }
        }
        return true;
    }

    public void assertServiceable(Address address) {
        if (!isServiceable(address.getPincode())) {
            throw new BadRequestException(
                    "Delivery is currently not available for pincode " + address.getPincode());
        }
    }

    public BigDecimal calculateFarmerDeliveryCharge(FarmerProfile farmer,
                                                    Address deliveryAddress,
                                                    BigDecimal farmerSubtotal) {
        if (farmerSubtotal.compareTo(FREE_DELIVERY_THRESHOLD) >= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        boolean sameState = farmer.getState() != null
                && deliveryAddress.getState() != null
                && farmer.getState().trim().equalsIgnoreCase(deliveryAddress.getState().trim());
        return sameState ? SAME_STATE_FEE : INTER_STATE_FEE;
    }

    public String validateIdempotencyKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new BadRequestException("Idempotency-Key header is required");
        }
        String trimmed = rawKey.trim();
        if (!VALID_IDEMPOTENCY_KEY.matcher(trimmed).matches()) {
            throw new BadRequestException(
                    "Idempotency-Key must be 8-100 characters using letters, digits, '.', '_' or '-'");
        }
        return trimmed;
    }
}
