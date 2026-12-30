package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ProductImageResponse;
import com.agriconnect.backend.dto.PublicProductDetailResponse;
import com.agriconnect.backend.dto.PublicProductSummaryResponse;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.ProductImageMapper;
import com.agriconnect.backend.mapper.PublicProductMapper;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.ProductSpecifications;
import com.agriconnect.backend.service.PublicProductService;
import com.agriconnect.backend.service.impl.ProductActivitySupport.PrivacySafePopularity;
import com.agriconnect.backend.service.impl.ProductActivitySupport.ScoredProduct;
import com.agriconnect.backend.util.PaginationUtil;
import com.agriconnect.backend.util.ProductPolicy;
import com.agriconnect.backend.util.ProductSearchSupport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class PublicProductServiceImpl implements PublicProductService {

    private static final int RANKED_CANDIDATE_CAP = 200;

    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final PublicProductMapper publicProductMapper;
    private final ProductImageMapper productImageMapper;
    private final ProductActivitySupport activitySupport;

    public PublicProductServiceImpl(ProductRepository productRepository,
                                    ProductImageRepository productImageRepository,
                                    PublicProductMapper publicProductMapper,
                                    ProductImageMapper productImageMapper,
                                    ProductActivitySupport activitySupport) {
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.publicProductMapper = publicProductMapper;
        this.productImageMapper = productImageMapper;
        this.activitySupport = activitySupport;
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
            String location,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        String normalizedSearch = ProductSearchSupport.normalizeAndValidateSearch(search);
        validatePriceRange(minPrice, maxPrice);
        String explicitLocation = (location != null && !location.isBlank()) ? location.trim() : null;

        ProductSearchSupport.ShoppingIntent intent = normalizedSearch != null
                ? ProductSearchSupport.extractShoppingIntent(normalizedSearch)
                : null;
        boolean hasStructuredNl = intent != null && (intent.minPrice() != null
                || intent.maxPrice() != null
                || intent.inStockOnly() != null
                || intent.locationHint() != null);

        String effectiveSearch = hasStructuredNl ? intent.cleanedQuery() : normalizedSearch;
        BigDecimal effectiveMinPrice = minPrice != null ? minPrice : (hasStructuredNl ? intent.minPrice() : null);
        BigDecimal effectiveMaxPrice = maxPrice != null ? maxPrice : (hasStructuredNl ? intent.maxPrice() : null);
        FarmingType effectiveFarmingType = farmingType != null ? farmingType : (hasStructuredNl ? intent.farmingType() : null);
        Boolean effectiveInStockOnly = Boolean.TRUE.equals(inStockOnly)
                ? Boolean.TRUE
                : (hasStructuredNl ? intent.inStockOnly() : inStockOnly);
        String effectiveLocation = explicitLocation != null ? explicitLocation : (hasStructuredNl ? intent.locationHint() : null);

        if (effectiveMinPrice != null && effectiveMaxPrice != null && effectiveMinPrice.compareTo(effectiveMaxPrice) > 0) {
            effectiveMinPrice = minPrice;
            effectiveMaxPrice = maxPrice;
        }

        Pageable requestedPageable = PaginationUtil.createPageable(
                page, size, sortBy, sortDir,
                ProductSpecifications.ALLOWED_SORT_FIELDS, "createdAt");

        String effectiveSortField = (sortBy == null || sortBy.isBlank()) ? "createdAt" : sortBy.trim();
        boolean ascending = sortDir != null && sortDir.trim().equalsIgnoreCase("asc");
        List<String> tokens = ProductSearchSupport.tokenize(effectiveSearch);

        if ("relevance".equals(effectiveSortField) || "popularity".equals(effectiveSortField)) {
            Page<Product> rankedPage = browseWithApplicationRanking(
                    effectiveSearch, tokens, categoryId, categorySlug, effectiveMinPrice, effectiveMaxPrice,
                    effectiveFarmingType, effectiveInStockOnly, effectiveLocation,
                    requestedPageable, effectiveSortField, ascending);
            return mapPageResponse(rankedPage);
        }

        Page<Product> result = productRepository.findAll(
                ProductSpecifications.publicCatalog(
                        effectiveSearch, categoryId, categorySlug, effectiveMinPrice, effectiveMaxPrice,
                        effectiveFarmingType, effectiveInStockOnly, effectiveLocation),
                requestedPageable);

        if (result.isEmpty() && effectiveSearch != null
                && effectiveSearch.length() >= 3 && requestedPageable.getPageNumber() == 0) {
            BigDecimal finalMin = effectiveMinPrice;
            BigDecimal finalMax = effectiveMaxPrice;
            List<ScoredProduct> fuzzy = activitySupport.findBoundedFuzzyMatches(
                    categoryId, categorySlug, finalMin, finalMax, effectiveFarmingType, effectiveInStockOnly,
                    effectiveSearch, tokens);
            if (effectiveLocation != null) {
                fuzzy = fuzzy.stream()
                        .filter(item -> matchesLocation(item.product(), effectiveLocation))
                        .toList();
            }
            if (!fuzzy.isEmpty()) {
                Comparator<Product> comparator = buildStandardFieldComparator(effectiveSortField, ascending);
                List<Product> sorted = fuzzy.stream()
                        .map(ScoredProduct::product)
                        .sorted(comparator)
                        .toList();
                return mapPageResponse(slicePage(sorted, requestedPageable));
            }
        }

        return mapPageResponse(result);
    }

    private Page<Product> browseWithApplicationRanking(
            String normalizedSearch,
            List<String> tokens,
            UUID categoryId,
            String categorySlug,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            FarmingType farmingType,
            Boolean inStockOnly,
            String location,
            Pageable requestedPageable,
            String sortField,
            boolean ascending) {
        List<Product> directCandidates = productRepository.findAll(
                ProductSpecifications.publicCatalog(
                        normalizedSearch, categoryId, categorySlug, minPrice, maxPrice, farmingType, inStockOnly, location),
                PageRequest.of(0, RANKED_CANDIDATE_CAP, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();

        if ("relevance".equals(sortField)) {
            List<ScoredProduct> scored;
            if (normalizedSearch != null && directCandidates.isEmpty() && normalizedSearch.length() >= 3) {
                scored = activitySupport.findBoundedFuzzyMatches(
                        categoryId, categorySlug, minPrice, maxPrice, farmingType, inStockOnly,
                        normalizedSearch, tokens);
                if (location != null) {
                    scored = scored.stream().filter(item -> matchesLocation(item.product(), location)).toList();
                }
            } else if (normalizedSearch != null) {
                scored = directCandidates.stream()
                        .map(p -> new ScoredProduct(p, ProductSearchSupport.scoreProduct(p, normalizedSearch, tokens, false)))
                        .filter(item -> item.score().score() > 0)
                        .toList();
            } else {
                scored = directCandidates.stream()
                        .map(p -> new ScoredProduct(p, new ProductSearchSupport.SearchScore(
                                (p.getAvailableQuantity() != null
                                        && p.getAvailableQuantity().compareTo(BigDecimal.ZERO) > 0 ? 10 : 0)
                                        + (p.isOrganicVerified() ? 3 : 0),
                                false)))
                        .toList();
            }

            Comparator<ScoredProduct> comp = Comparator.comparingInt(item -> item.score().score());
            if (!ascending) {
                comp = comp.reversed();
            }
            comp = comp.thenComparing(item -> item.product().getCreatedAt(), Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(item -> item.product().getId());

            List<Product> sorted = scored.stream().sorted(comp).map(ScoredProduct::product).toList();
            return slicePage(sorted, requestedPageable);
        }

        // Popularity sorting with strict k-anonymity suppression + deterministic catalog fallback
        List<Product> baseCandidates = directCandidates;
        if (normalizedSearch != null && baseCandidates.isEmpty() && normalizedSearch.length() >= 3) {
            List<ScoredProduct> fuzzy = activitySupport.findBoundedFuzzyMatches(
                    categoryId, categorySlug, minPrice, maxPrice, farmingType, inStockOnly,
                    normalizedSearch, tokens);
            if (location != null) {
                fuzzy = fuzzy.stream().filter(item -> matchesLocation(item.product(), location)).toList();
            }
            baseCandidates = fuzzy.stream()
                    .map(ScoredProduct::product)
                    .toList();
        }
        Map<UUID, PrivacySafePopularity> activityMap = activitySupport.loadPrivacySafePopularity();
        Comparator<Product> popComp = Comparator
                .comparing((Product p) -> activityMap.getOrDefault(p.getId(), PrivacySafePopularity.SUPPRESSED).popularityQualified())
                .thenComparingLong(p -> activityMap.getOrDefault(p.getId(), PrivacySafePopularity.SUPPRESSED).safeScore())
                .thenComparing(p -> activityMap.getOrDefault(p.getId(), PrivacySafePopularity.SUPPRESSED).topRatedQualified())
                .thenComparingDouble(p -> activityMap.getOrDefault(p.getId(), PrivacySafePopularity.SUPPRESSED).safeAvgRating())
                .thenComparing(p -> p.getAvailableQuantity() != null && p.getAvailableQuantity().compareTo(BigDecimal.ZERO) > 0)
                .thenComparing(Product::isOrganicVerified)
                .thenComparing(Product::getCreatedAt, Comparator.nullsFirst(Comparator.naturalOrder()));
        if (!ascending) {
            popComp = popComp.reversed();
        }
        popComp = popComp.thenComparing(Product::getId);

        List<Product> sorted = baseCandidates.stream().sorted(popComp).toList();
        return slicePage(sorted, requestedPageable);
    }

    private boolean matchesLocation(Product product, String location) {
        if (location == null || location.isBlank()) {
            return true;
        }
        String needle = location.trim().toLowerCase(Locale.ROOT);
        String loc = product.getLocation() != null ? product.getLocation().toLowerCase(Locale.ROOT) : "";
        String city = product.getFarmer().getCity() != null ? product.getFarmer().getCity().toLowerCase(Locale.ROOT) : "";
        String state = product.getFarmer().getState() != null ? product.getFarmer().getState().toLowerCase(Locale.ROOT) : "";
        String farm = product.getFarmer().getFarmName() != null ? product.getFarmer().getFarmName().toLowerCase(Locale.ROOT) : "";
        return loc.contains(needle) || city.contains(needle) || state.contains(needle) || farm.contains(needle);
    }

    private Page<Product> slicePage(List<Product> sorted, Pageable pageable) {
        int start = (int) Math.min(pageable.getOffset(), sorted.size());
        int end = Math.min(start + pageable.getPageSize(), sorted.size());
        return new PageImpl<>(sorted.subList(start, end), pageable, sorted.size());
    }

    private PageResponse<PublicProductSummaryResponse> mapPageResponse(Page<Product> page) {
        List<UUID> productIds = page.getContent().stream()
                .map(Product::getId)
                .toList();

        Map<UUID, String> primaryImages = ProductPolicy.loadPrimaryImageUrls(
                productImageRepository, productIds);

        Page<PublicProductSummaryResponse> mapped = page.map(
                product -> publicProductMapper.toSummary(product, primaryImages.get(product.getId())));

        return PageResponse.from(mapped);
    }

    private Comparator<Product> buildStandardFieldComparator(String sortField, boolean ascending) {
        Comparator<Product> comp = switch (sortField) {
            case "price" -> Comparator.comparing(Product::getPrice);
            case "name" -> Comparator.comparing(Product::getName, String.CASE_INSENSITIVE_ORDER);
            case "availableQuantity" -> Comparator.comparing(Product::getAvailableQuantity);
            case "updatedAt" -> Comparator.comparing(Product::getUpdatedAt, Comparator.nullsFirst(Comparator.naturalOrder()));
            default -> Comparator.comparing(Product::getCreatedAt, Comparator.nullsFirst(Comparator.naturalOrder()));
        };
        if (!ascending) {
            comp = comp.reversed();
        }
        return comp.thenComparing(Product::getId);
    }

    @Override
    @Transactional(readOnly = true)
    public PublicProductDetailResponse getProductDetails(UUID productId) {
        Product product = productRepository.findWithDetailsById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));

        if (!ProductPolicy.isPubliclyAvailable(product)) {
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
}
