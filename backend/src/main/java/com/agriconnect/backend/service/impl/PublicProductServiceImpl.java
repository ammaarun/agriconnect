package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ProductImageResponse;
import com.agriconnect.backend.dto.PublicProductDetailResponse;
import com.agriconnect.backend.dto.PublicProductSummaryResponse;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.ProductImage;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.ProductImageMapper;
import com.agriconnect.backend.mapper.PublicProductMapper;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.ProductSpecifications;
import com.agriconnect.backend.service.PublicProductService;
import com.agriconnect.backend.util.PaginationUtil;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class PublicProductServiceImpl implements PublicProductService {

    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final PublicProductMapper publicProductMapper;
    private final ProductImageMapper productImageMapper;

    public PublicProductServiceImpl(ProductRepository productRepository,
                                    ProductImageRepository productImageRepository,
                                    PublicProductMapper publicProductMapper,
                                    ProductImageMapper productImageMapper) {
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.publicProductMapper = publicProductMapper;
        this.productImageMapper = productImageMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PublicProductSummaryResponse> browseProducts(
            String search,
            UUID categoryId,
            String categorySlug,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            FarmingType farmingType,
            Boolean inStockOnly,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        validatePriceRange(minPrice, maxPrice);

        Pageable pageable = PaginationUtil.createPageable(
                page, size, sortBy, sortDir,
                ProductSpecifications.ALLOWED_SORT_FIELDS, "createdAt");

        Page<Product> result = productRepository.findAll(
                ProductSpecifications.publicCatalog(
                        search, categoryId, categorySlug, minPrice, maxPrice, farmingType, inStockOnly),
                pageable);

        List<UUID> productIds = result.getContent().stream()
                .map(Product::getId)
                .toList();

        Map<UUID, String> primaryImages = productIds.isEmpty()
                ? Map.of()
                : productImageRepository.findByProductIdInAndPrimaryImageTrue(productIds).stream()
                        .collect(Collectors.toMap(
                                img -> img.getProduct().getId(),
                                ProductImage::getImageUrl,
                                (first, second) -> first));

        Page<PublicProductSummaryResponse> mapped = result.map(
                product -> publicProductMapper.toSummary(product, primaryImages.get(product.getId())));

        return PageResponse.from(mapped);
    }

    @Override
    @Transactional(readOnly = true)
    public PublicProductDetailResponse getProductDetails(UUID productId) {
        Product product = productRepository.findWithDetailsById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));

        if (!isPubliclyVisible(product)) {
            throw new ResourceNotFoundException("Product not found");
        }

        List<ProductImageResponse> images = productImageRepository
                .findByProductIdOrderBySortOrderAsc(productId).stream()
                .map(productImageMapper::toResponse)
                .toList();

        return publicProductMapper.toDetail(product, images);
    }

    private void validatePriceRange(BigDecimal minPrice, BigDecimal maxPrice) {
        if (minPrice != null && minPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("minPrice cannot be negative");
        }
        if (maxPrice != null && maxPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("maxPrice cannot be negative");
        }
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new BadRequestException("minPrice cannot be greater than maxPrice");
        }
    }

    private boolean isPubliclyVisible(Product product) {
        return product.getApprovalStatus() == ApprovalStatus.APPROVED
                && product.isActive()
                && product.getCategory().isActive()
                && product.getFarmer().getApprovalStatus() == ApprovalStatus.APPROVED
                && product.getFarmer().getUser().getStatus() == AccountStatus.ACTIVE;
    }
}
