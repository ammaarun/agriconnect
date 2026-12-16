package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ProductReviewsSummaryResponse;
import com.agriconnect.backend.dto.PublicProductDetailResponse;
import com.agriconnect.backend.dto.PublicProductSummaryResponse;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.service.PublicProductService;
import com.agriconnect.backend.service.ReviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.UUID;

// Public product catalogue: anyone can browse approved and active products (see SecurityConfig).
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final PublicProductService publicProductService;
    private final ReviewService reviewService;

    public ProductController(PublicProductService publicProductService, ReviewService reviewService) {
        this.publicProductService = publicProductService;
        this.reviewService = reviewService;
    }

    @GetMapping
    public PageResponse<PublicProductSummaryResponse> browseProducts(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) String categorySlug,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) FarmingType farmingType,
            @RequestParam(required = false) Boolean inStockOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        return publicProductService.browseProducts(
                search, categoryId, categorySlug, minPrice, maxPrice,
                farmingType, inStockOnly, page, size, sortBy, sortDir);
    }

    @GetMapping("/{id}")
    public PublicProductDetailResponse getProductDetails(@PathVariable UUID id) {
        return publicProductService.getProductDetails(id);
    }

    @GetMapping("/{id}/reviews")
    public ProductReviewsSummaryResponse listProductReviews(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return reviewService.listPublicProductReviews(id, page, size);
    }
}
