package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.AddWishlistItemRequest;
import com.agriconnect.backend.dto.WishlistResponse;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.entity.Wishlist;
import com.agriconnect.backend.entity.WishlistItem;
import com.agriconnect.backend.exception.DuplicateResourceException;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.WishlistMapper;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.repository.WishlistItemRepository;
import com.agriconnect.backend.repository.WishlistRepository;
import com.agriconnect.backend.service.WishlistService;
import com.agriconnect.backend.util.ProductPolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class WishlistServiceImpl implements WishlistService {

    private final WishlistRepository wishlistRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final UserRepository userRepository;
    private final WishlistMapper wishlistMapper;
    private final ProductActivitySupport activitySupport;

    public WishlistServiceImpl(WishlistRepository wishlistRepository,
                               WishlistItemRepository wishlistItemRepository,
                               ProductRepository productRepository,
                               ProductImageRepository productImageRepository,
                               UserRepository userRepository,
                               WishlistMapper wishlistMapper) {
        this(wishlistRepository, wishlistItemRepository, productRepository, productImageRepository,
                userRepository, wishlistMapper, null);
    }

    @Autowired
    public WishlistServiceImpl(WishlistRepository wishlistRepository,
                               WishlistItemRepository wishlistItemRepository,
                               ProductRepository productRepository,
                               ProductImageRepository productImageRepository,
                               UserRepository userRepository,
                               WishlistMapper wishlistMapper,
                               ProductActivitySupport activitySupport) {
        this.wishlistRepository = wishlistRepository;
        this.wishlistItemRepository = wishlistItemRepository;
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.userRepository = userRepository;
        this.wishlistMapper = wishlistMapper;
        this.activitySupport = activitySupport;
    }

    @Override
    @Transactional
    public WishlistResponse getWishlist(UUID userId) {
        Wishlist wishlist = getOrCreateWishlist(userId);
        return buildWishlistResponse(wishlist);
    }

    @Override
    @Transactional
    public WishlistResponse addItem(UUID userId, AddWishlistItemRequest request) {
        Product product = productRepository.findWithDetailsById(request.productId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (!ProductPolicy.isPubliclyAvailable(product)) {
            throw new InvalidStateException("Product is not available");
        }

        Wishlist wishlist = getOrCreateWishlist(userId);
        if (wishlistItemRepository.existsByWishlistIdAndProductId(wishlist.getId(), product.getId())) {
            throw new DuplicateResourceException("Product is already in your wishlist");
        }

        WishlistItem item = new WishlistItem();
        item.setWishlist(wishlist);
        item.setProduct(product);
        wishlistItemRepository.saveAndFlush(item);
        if (activitySupport != null) activitySupport.invalidatePopularityCache();

        return buildWishlistResponse(wishlist);
    }

    @Override
    @Transactional
    public WishlistResponse removeItem(UUID userId, UUID productId) {
        Wishlist wishlist = getOrCreateWishlist(userId);
        WishlistItem item = wishlistItemRepository.findByWishlistIdAndProductId(wishlist.getId(), productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product is not in your wishlist"));

        wishlistItemRepository.delete(item);
        wishlistItemRepository.flush();
        if (activitySupport != null) activitySupport.invalidatePopularityCache();

        return buildWishlistResponse(wishlist);
    }

    private Wishlist getOrCreateWishlist(UUID userId) {
        return wishlistRepository.findByUserId(userId)
                .orElseGet(() -> {
                    User user = userRepository.findById(userId)
                            .orElseThrow(() -> new ResourceNotFoundException("User not found"));
                    Wishlist wishlist = new Wishlist();
                    wishlist.setUser(user);
                    return wishlistRepository.saveAndFlush(wishlist);
                });
    }

    private WishlistResponse buildWishlistResponse(Wishlist wishlist) {
        List<WishlistItem> items = wishlistItemRepository
                .findByWishlistIdOrderByCreatedAtAsc(wishlist.getId());
        List<UUID> productIds = items.stream()
                .map(item -> item.getProduct().getId())
                .toList();
        Map<UUID, String> primaryImages = ProductPolicy.loadPrimaryImageUrls(
                productImageRepository, productIds);
        return wishlistMapper.toResponse(wishlist, items, primaryImages);
    }
}
