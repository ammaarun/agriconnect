package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.CreateReviewRequest;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ProductReviewsSummaryResponse;
import com.agriconnect.backend.dto.ReviewResponse;
import com.agriconnect.backend.entity.OrderItem;
import com.agriconnect.backend.entity.Review;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.ReviewStatus;
import com.agriconnect.backend.exception.DuplicateResourceException;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.ReviewMapper;
import com.agriconnect.backend.repository.OrderItemRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.ReviewRepository;
import com.agriconnect.backend.service.ReviewService;
import com.agriconnect.backend.util.PaginationUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ReviewServiceImpl implements ReviewService {

    private final ReviewRepository reviewRepository;
    private final OrderItemRepository orderItemRepository;
    private final ProductRepository productRepository;
    private final ReviewMapper reviewMapper;
    private final ProductActivitySupport activitySupport;

    public ReviewServiceImpl(ReviewRepository reviewRepository,
                             OrderItemRepository orderItemRepository,
                             ProductRepository productRepository,
                             ReviewMapper reviewMapper) {
        this(reviewRepository, orderItemRepository, productRepository, reviewMapper, null);
    }

    @Autowired
    public ReviewServiceImpl(ReviewRepository reviewRepository,
                             OrderItemRepository orderItemRepository,
                             ProductRepository productRepository,
                             ReviewMapper reviewMapper,
                             ProductActivitySupport activitySupport) {
        this.reviewRepository = reviewRepository;
        this.orderItemRepository = orderItemRepository;
        this.productRepository = productRepository;
        this.reviewMapper = reviewMapper;
        this.activitySupport = activitySupport;
    }

    @Override
    @Transactional
    public ReviewResponse create(UUID userId, CreateReviewRequest request) {
        OrderItem orderItem = orderItemRepository.findWithOrderById(request.orderItemId())
                .orElseThrow(() -> new ResourceNotFoundException("Order item not found"));

        if (!orderItem.getFarmerOrder().getOrder().getUser().getId().equals(userId)) {
            throw new AccessDeniedException("You can only review items you purchased");
        }
        if (orderItem.getFarmerOrder().getStatus() != FarmerOrderStatus.DELIVERED) {
            throw new InvalidStateException("You can only review delivered items");
        }
        if (reviewRepository.existsByOrderItemId(orderItem.getId())) {
            throw new DuplicateResourceException("You have already reviewed this order item");
        }

        Review review = new Review();
        review.setOrderItem(orderItem);
        review.setProduct(orderItem.getProduct());
        review.setUser(orderItem.getFarmerOrder().getOrder().getUser());
        review.setRating(request.rating());
        review.setComment(request.comment() != null && !request.comment().isBlank()
                ? request.comment().trim()
                : null);
        review.setStatus(ReviewStatus.VISIBLE);

        ReviewResponse saved = reviewMapper.toResponse(reviewRepository.saveAndFlush(review));
        if (activitySupport != null) {
            activitySupport.invalidatePopularityCache();
        }
        return saved;
    }

    @Override
    @Transactional(readOnly = true)
    public ProductReviewsSummaryResponse listPublicProductReviews(UUID productId, int page, int size) {
        if (!productRepository.existsById(productId)) {
            throw new ResourceNotFoundException("Product not found");
        }
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), PaginationUtil.MAX_PAGE_SIZE));

        Page<Review> reviews = reviewRepository.findByProductIdAndStatusOrderByCreatedAtDesc(
                productId, ReviewStatus.VISIBLE, pageable);
        double avg = Math.round(reviewRepository.findAverageRating(productId, ReviewStatus.VISIBLE) * 10.0) / 10.0;
        long total = reviewRepository.countByProductIdAndStatus(productId, ReviewStatus.VISIBLE);

        return new ProductReviewsSummaryResponse(
                productId, avg, total, PageResponse.from(reviews.map(reviewMapper::toResponse)));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ReviewResponse> listAdminReviews(ReviewStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), PaginationUtil.MAX_PAGE_SIZE));

        Page<Review> reviews = (status == null)
                ? reviewRepository.findAllByOrderByCreatedAtDesc(pageable)
                : reviewRepository.findByStatusOrderByCreatedAtDesc(status, pageable);

        return PageResponse.from(reviews.map(reviewMapper::toResponse));
    }

    @Override
    @Transactional
    public ReviewResponse updateVisibility(UUID reviewId, ReviewStatus status) {
        Review review = reviewRepository.findWithDetailsById(reviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Review not found"));
        review.setStatus(status);
        ReviewResponse saved = reviewMapper.toResponse(reviewRepository.saveAndFlush(review));
        if (activitySupport != null) {
            activitySupport.invalidatePopularityCache();
        }
        return saved;
    }
}
