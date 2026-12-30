package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ProductComparisonResponse;
import com.agriconnect.backend.dto.ProductRecommendationResponse;
import com.agriconnect.backend.dto.ProductReviewsSummaryResponse;
import com.agriconnect.backend.dto.ProductSearchSuggestionsResponse;
import com.agriconnect.backend.dto.PublicProductDetailResponse;
import com.agriconnect.backend.dto.PublicProductSummaryResponse;
import com.agriconnect.backend.dto.TrendingDiscoveryResponse;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.service.ProductIntelligenceService;
import com.agriconnect.backend.service.PublicProductService;
import com.agriconnect.backend.service.ReviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

// Public product catalogue: anyone can browse approved and active products (see SecurityConfig).
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final PublicProductService publicProductService;
    private final ProductIntelligenceService productIntelligenceService;
    private final ReviewService reviewService;

    public ProductController(PublicProductService publicProductService,
                             ProductIntelligenceService productIntelligenceService,
                             ReviewService reviewService) {
        this.publicProductService = publicProductService;
        this.productIntelligenceService = productIntelligenceService;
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
            @RequestParam(required = false) String location,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        return publicProductService.browseProducts(
                search, categoryId, categorySlug, minPrice, maxPrice,
                farmingType, inStockOnly, location, page, size, sortBy, sortDir);
    }

    @GetMapping("/compare")
    public ProductComparisonResponse compareProducts(@RequestParam List<UUID> ids) {
        return productIntelligenceService.compareProducts(ids);
    }

    @GetMapping("/suggestions")
    public ProductSearchSuggestionsResponse suggestProducts(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "6") int limit) {
        return productIntelligenceService.getSearchSuggestions(q, limit);
    }

    @GetMapping("/trending")
    public TrendingDiscoveryResponse trendingProducts(
            @RequestParam(defaultValue = "8") int limit) {
        return productIntelligenceService.getTrendingProducts(limit);
    }

    @GetMapping("/{id}")
    public PublicProductDetailResponse getProductDetails(@PathVariable UUID id) {
        return publicProductService.getProductDetails(id);
    }

    @GetMapping("/{id}/related")
    public List<ProductRecommendationResponse> getRelatedProducts(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "4") int limit) {
        return productIntelligenceService.getRelatedProducts(id, limit);
    }

    @GetMapping("/{id}/alternatives")
    public List<ProductRecommendationResponse> getProductAlternatives(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "4") int limit) {
        return productIntelligenceService.getProductAlternatives(id, limit);
    }

    @GetMapping("/{id}/reviews")
    public ProductReviewsSummaryResponse listProductReviews(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return reviewService.listPublicProductReviews(id, page, size);
    }
}
