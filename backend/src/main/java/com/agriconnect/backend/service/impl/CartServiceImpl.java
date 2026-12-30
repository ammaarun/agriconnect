package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.AddCartItemRequest;
import com.agriconnect.backend.dto.CartResponse;
import com.agriconnect.backend.dto.UpdateCartItemRequest;
import com.agriconnect.backend.entity.Cart;
import com.agriconnect.backend.entity.CartItem;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.CartMapper;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.CartRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.CartService;
import com.agriconnect.backend.util.ProductPolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class CartServiceImpl implements CartService {

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final UserRepository userRepository;
    private final CartMapper cartMapper;
    private final ProductActivitySupport activitySupport;

    public CartServiceImpl(CartRepository cartRepository,
                           CartItemRepository cartItemRepository,
                           ProductRepository productRepository,
                           ProductImageRepository productImageRepository,
                           UserRepository userRepository,
                           CartMapper cartMapper) {
        this(cartRepository, cartItemRepository, productRepository, productImageRepository,
                userRepository, cartMapper, null);
    }

    @Autowired
    public CartServiceImpl(CartRepository cartRepository,
                           CartItemRepository cartItemRepository,
                           ProductRepository productRepository,
                           ProductImageRepository productImageRepository,
                           UserRepository userRepository,
                           CartMapper cartMapper,
                           ProductActivitySupport activitySupport) {
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.userRepository = userRepository;
        this.cartMapper = cartMapper;
        this.activitySupport = activitySupport;
    }

    @Override
    @Transactional
    public CartResponse getCart(UUID userId) {
        Cart cart = getOrCreateCart(userId);
        return buildCartResponse(cart);
    }

    @Override
    @Transactional
    public CartResponse addItem(UUID userId, AddCartItemRequest request) {
        Product product = findPurchasableProduct(request.productId());
        Cart cart = getOrCreateCart(userId);

        CartItem item = cartItemRepository.findByCartIdAndProductId(cart.getId(), product.getId())
                .orElse(null);

        BigDecimal newQuantity = (item == null)
                ? request.quantity()
                : item.getQuantity().add(request.quantity());

        validateStock(product, newQuantity);

        if (item == null) {
            item = new CartItem();
            item.setCart(cart);
            item.setProduct(product);
        }
        item.setQuantity(newQuantity);
        cartItemRepository.saveAndFlush(item);
        invalidatePopularityCache();

        return buildCartResponse(cart);
    }

    @Override
    @Transactional
    public CartResponse updateItemQuantity(UUID userId, UUID productId, UpdateCartItemRequest request) {
        Cart cart = getOrCreateCart(userId);
        CartItem item = cartItemRepository.findByCartIdAndProductId(cart.getId(), productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product is not in your cart"));

        Product product = item.getProduct();
        if (!ProductPolicy.isPubliclyAvailable(product)) {
            throw new InvalidStateException("Product is no longer available for purchase");
        }
        validateStock(product, request.quantity());

        item.setQuantity(request.quantity());
        cartItemRepository.saveAndFlush(item);

        return buildCartResponse(cart);
    }

    @Override
    @Transactional
    public CartResponse removeItem(UUID userId, UUID productId) {
        Cart cart = getOrCreateCart(userId);
        CartItem item = cartItemRepository.findByCartIdAndProductId(cart.getId(), productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product is not in your cart"));

        cartItemRepository.delete(item);
        cartItemRepository.flush();
        invalidatePopularityCache();

        return buildCartResponse(cart);
    }

    @Override
    @Transactional
    public CartResponse clearCart(UUID userId) {
        Cart cart = getOrCreateCart(userId);
        cartItemRepository.deleteByCartId(cart.getId());
        cartItemRepository.flush();
        invalidatePopularityCache();
        return buildCartResponse(cart);
    }

    private void invalidatePopularityCache() {
        if (activitySupport != null) {
            activitySupport.invalidatePopularityCache();
        }
    }

    private Cart getOrCreateCart(UUID userId) {
        return cartRepository.findByUserId(userId)
                .orElseGet(() -> {
                    User user = userRepository.findById(userId)
                            .orElseThrow(() -> new ResourceNotFoundException("User not found"));
                    Cart cart = new Cart();
                    cart.setUser(user);
                    return cartRepository.saveAndFlush(cart);
                });
    }

    private Product findPurchasableProduct(UUID productId) {
        Product product = productRepository.findWithDetailsById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (!ProductPolicy.isPubliclyAvailable(product)) {
            throw new InvalidStateException("Product is not available for purchase");
        }
        return product;
    }

    private void validateStock(Product product, BigDecimal requestedQuantity) {
        if (requestedQuantity.compareTo(product.getAvailableQuantity()) > 0) {
            throw new BadRequestException(
                    "Requested quantity exceeds available stock (" + product.getAvailableQuantity() + ")");
        }
    }

    private CartResponse buildCartResponse(Cart cart) {
        List<CartItem> items = cartItemRepository.findByCartIdOrderByCreatedAtAsc(cart.getId());
        List<UUID> productIds = items.stream()
                .map(item -> item.getProduct().getId())
                .toList();
        Map<UUID, String> primaryImages = ProductPolicy.loadPrimaryImageUrls(
                productImageRepository, productIds);
        return cartMapper.toResponse(cart, items, primaryImages);
    }
}
