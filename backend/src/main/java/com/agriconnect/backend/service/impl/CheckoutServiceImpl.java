package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.CheckoutFarmerGroupResponse;
import com.agriconnect.backend.dto.CheckoutItemResponse;
import com.agriconnect.backend.dto.CheckoutPreviewRequest;
import com.agriconnect.backend.dto.CheckoutPreviewResponse;
import com.agriconnect.backend.entity.Address;
import com.agriconnect.backend.entity.Cart;
import com.agriconnect.backend.entity.CartItem;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.DuplicateResourceException;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.AddressMapper;
import com.agriconnect.backend.repository.AddressRepository;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.CartRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.service.CheckoutService;
import com.agriconnect.backend.service.DeliveryPricingService;
import com.agriconnect.backend.util.ProductPolicy;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class CheckoutServiceImpl implements CheckoutService {

    private final AddressRepository addressRepository;
    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final OrderRepository orderRepository;
    private final DeliveryPricingService deliveryPricingService;
    private final AddressMapper addressMapper;

    public CheckoutServiceImpl(AddressRepository addressRepository,
                               CartRepository cartRepository,
                               CartItemRepository cartItemRepository,
                               OrderRepository orderRepository,
                               DeliveryPricingService deliveryPricingService,
                               AddressMapper addressMapper) {
        this.addressRepository = addressRepository;
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.orderRepository = orderRepository;
        this.deliveryPricingService = deliveryPricingService;
        this.addressMapper = addressMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public CheckoutPreviewResponse preview(UUID userId, CheckoutPreviewRequest request, String idempotencyKey) {
        Address address = addressRepository.findById(request.addressId())
                .orElseThrow(() -> new ResourceNotFoundException("Address not found"));
        if (!address.getUser().getId().equals(userId)) {
            throw new AccessDeniedException("You do not own this address");
        }
        deliveryPricingService.assertServiceable(address);

        String resolvedKey;
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            resolvedKey = deliveryPricingService.validateIdempotencyKey(idempotencyKey);
            if (orderRepository.findByUserIdAndIdempotencyKey(userId, resolvedKey).isPresent()) {
                throw new DuplicateResourceException("An order with this Idempotency-Key already exists");
            }
        } else {
            resolvedKey = UUID.randomUUID().toString();
        }

        Cart cart = cartRepository.findByUserId(userId)
                .orElseThrow(() -> new BadRequestException("Your cart is empty"));
        List<CartItem> cartItems = cartItemRepository.findByCartIdOrderByCreatedAtAsc(cart.getId());
        if (cartItems.isEmpty()) {
            throw new BadRequestException("Your cart is empty");
        }

        Map<UUID, List<CartItem>> groupedByFarmer = new LinkedHashMap<>();
        for (CartItem item : cartItems) {
            Product product = item.getProduct();
            if (!ProductPolicy.isPubliclyAvailable(product)) {
                throw new InvalidStateException("Product '" + product.getName() + "' is no longer available");
            }
            if (item.getQuantity().compareTo(product.getAvailableQuantity()) > 0) {
                throw new BadRequestException("Insufficient stock for '" + product.getName() + "'");
            }
            groupedByFarmer.computeIfAbsent(product.getFarmer().getId(), k -> new ArrayList<>()).add(item);
        }

        List<CheckoutFarmerGroupResponse> shipments = new ArrayList<>();
        BigDecimal grandSubtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal grandDelivery = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        for (List<CartItem> farmerItems : groupedByFarmer.values()) {
            FarmerProfile farmer = farmerItems.getFirst().getProduct().getFarmer();
            List<CheckoutItemResponse> itemResponses = new ArrayList<>();
            BigDecimal farmerSubtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

            for (CartItem cartItem : farmerItems) {
                Product product = cartItem.getProduct();
                BigDecimal lineTotal = product.getPrice()
                        .multiply(cartItem.getQuantity())
                        .setScale(2, RoundingMode.HALF_UP);
                farmerSubtotal = farmerSubtotal.add(lineTotal);
                itemResponses.add(new CheckoutItemResponse(
                        product.getId(),
                        product.getName(),
                        product.getUnit(),
                        product.getPrice(),
                        cartItem.getQuantity(),
                        lineTotal));
            }

            BigDecimal deliveryCharge = deliveryPricingService.calculateFarmerDeliveryCharge(
                    farmer, address, farmerSubtotal);
            BigDecimal farmerTotal = farmerSubtotal.add(deliveryCharge);

            shipments.add(new CheckoutFarmerGroupResponse(
                    farmer.getId(),
                    farmer.getFarmName(),
                    itemResponses,
                    farmerSubtotal,
                    deliveryCharge,
                    farmerTotal));

            grandSubtotal = grandSubtotal.add(farmerSubtotal);
            grandDelivery = grandDelivery.add(deliveryCharge);
        }

        BigDecimal grandTotal = grandSubtotal.add(grandDelivery);

        return new CheckoutPreviewResponse(
                addressMapper.toResponse(address),
                request.paymentMethod(),
                shipments,
                grandSubtotal,
                grandDelivery,
                grandTotal,
                resolvedKey);
    }
}
