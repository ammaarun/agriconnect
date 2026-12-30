package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.ConsumerContextResponse;
import com.agriconnect.backend.dto.ProductComparisonItemResponse;
import com.agriconnect.backend.dto.ProductComparisonResponse;
import com.agriconnect.backend.dto.ProductRecommendationResponse;
import com.agriconnect.backend.dto.ProductSearchSuggestionsResponse;
import com.agriconnect.backend.dto.ProductSuggestionItemResponse;
import com.agriconnect.backend.dto.PublicCategoryInfo;
import com.agriconnect.backend.dto.PublicProductSummaryResponse;
import com.agriconnect.backend.dto.TrendingDiscoveryResponse;
import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.UserContextPreference;
import com.agriconnect.backend.enums.ContextBudgetBand;
import com.agriconnect.backend.enums.ContextFarmingPreference;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.MekoContextScope;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.StockStatus;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.PublicProductMapper;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.OrderItemRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.ProductSpecifications;
import com.agriconnect.backend.repository.UserContextPreferenceRepository;
import com.agriconnect.backend.repository.WishlistItemRepository;
import com.agriconnect.backend.service.ProductIntelligenceService;
import com.agriconnect.backend.service.impl.ProductActivitySupport.PrivacySafePopularity;
import com.agriconnect.backend.service.impl.ProductActivitySupport.ScoredProduct;
import com.agriconnect.backend.util.ProductPolicy;
import com.agriconnect.backend.util.ProductSearchSupport;
import com.agriconnect.backend.util.PromptSafetySupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class ProductIntelligenceServiceImpl implements ProductIntelligenceService {

    private static final BigDecimal VALUE_MAX_PRICE = new BigDecimal("120.00");
    private static final int CATALOG_SCAN_CAP = 150;

    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final CategoryRepository categoryRepository;
    private final UserContextPreferenceRepository preferenceRepository;
    private final OrderItemRepository orderItemRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final CartItemRepository cartItemRepository;
    private final PublicProductMapper publicProductMapper;
    private final ProductActivitySupport activitySupport;

    public ProductIntelligenceServiceImpl(
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            CategoryRepository categoryRepository,
            UserContextPreferenceRepository preferenceRepository,
            OrderItemRepository orderItemRepository,
            WishlistItemRepository wishlistItemRepository,
            PublicProductMapper publicProductMapper,
            ProductActivitySupport activitySupport) {
        this(
                productRepository,
                productImageRepository,
                categoryRepository,
                preferenceRepository,
                orderItemRepository,
                wishlistItemRepository,
                null,
                publicProductMapper,
                activitySupport);
    }

    @Autowired
    public ProductIntelligenceServiceImpl(
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            CategoryRepository categoryRepository,
            UserContextPreferenceRepository preferenceRepository,
            OrderItemRepository orderItemRepository,
            WishlistItemRepository wishlistItemRepository,
            CartItemRepository cartItemRepository,
            PublicProductMapper publicProductMapper,
            ProductActivitySupport activitySupport) {
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.categoryRepository = categoryRepository;
        this.preferenceRepository = preferenceRepository;
        this.orderItemRepository = orderItemRepository;
        this.wishlistItemRepository = wishlistItemRepository;
        this.cartItemRepository = cartItemRepository;
        this.publicProductMapper = publicProductMapper;
        this.activitySupport = activitySupport;
    }

    @Override
    @Transactional(readOnly = true)
    public ProductSearchSuggestionsResponse getSearchSuggestions(String query, int limit) {
        String normalized = ProductSearchSupport.normalizeAndValidateSearch(query);
        int safeLimit = clampLimit(limit, 6, 10);

        List<Category> activeCategories = categoryRepository.findByActiveTrueOrderByNameAsc();
        if (normalized == null) {
            List<PublicCategoryInfo> topCategories = activeCategories.stream()
                    .limit(safeLimit)
                    .map(c -> new PublicCategoryInfo(c.getId(), c.getName(), c.getSlug()))
                    .toList();
            return new ProductSearchSuggestionsResponse("", false, List.of(), topCategories);
        }

        List<String> tokens = ProductSearchSupport.tokenize(normalized);
        List<PublicCategoryInfo> matchedCategories = activeCategories.stream()
                .filter(cat -> matchesAllTokens(cat.getName(), cat.getSlug(), tokens))
                .limit(Math.min(4, safeLimit))
                .map(c -> new PublicCategoryInfo(c.getId(), c.getName(), c.getSlug()))
                .toList();

        List<Product> directMatches = productRepository.findAll(
                ProductSpecifications.publicCatalog(normalized, null, null, null, null, null, null),
                PageRequest.of(0, 100, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();

        boolean fuzzyMatched = false;
        List<ScoredProduct> scored;
        if (!directMatches.isEmpty()) {
            scored = directMatches.stream()
                    .map(p -> new ScoredProduct(p, ProductSearchSupport.scoreProduct(p, normalized, tokens, false)))
                    .filter(item -> item.score().score() > 0)
                    .sorted(byRelevanceComparator())
                    .limit(safeLimit)
                    .toList();
        } else {
            List<ScoredProduct> fuzzy = activitySupport.findBoundedFuzzyMatches(
                    null, null, null, null, null, null, normalized, tokens);
            fuzzyMatched = !fuzzy.isEmpty();
            scored = fuzzy.stream().limit(safeLimit).toList();
        }

        Map<UUID, String> images = loadImages(scored.stream().map(ScoredProduct::product).toList());
        List<ProductSuggestionItemResponse> items = scored.stream()
                .map(item -> toSuggestionItem(item, tokens, images.get(item.product().getId())))
                .toList();

        return new ProductSearchSuggestionsResponse(normalized, fuzzyMatched, items, matchedCategories);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductRecommendationResponse> getRelatedProducts(UUID productId, int limit) {
        Product anchor = productRepository.findWithDetailsById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (!ProductPolicy.isPubliclyAvailable(anchor)) {
            throw new ResourceNotFoundException("Product not found");
        }
        int safeLimit = clampLimit(limit, 4, 12);

        Map<UUID, Product> candidateMap = new LinkedHashMap<>();
        List<Product> sameCategory = productRepository.findAll(
                ProductSpecifications.publicCatalog(
                        null, anchor.getCategory().getId(), null, null, null, null, null),
                PageRequest.of(0, 60, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();
        for (Product candidate : sameCategory) {
            if (!candidate.getId().equals(anchor.getId())) {
                candidateMap.put(candidate.getId(), candidate);
            }
        }

        if (candidateMap.size() < safeLimit) {
            List<Product> catalogFallback = productRepository.findAll(
                    ProductSpecifications.publicCatalog(null, null, null, null, null, null, null),
                    PageRequest.of(0, 60, Sort.by(Sort.Direction.DESC, "createdAt")))
                    .getContent();
            for (Product candidate : catalogFallback) {
                if (!candidate.getId().equals(anchor.getId())) {
                    candidateMap.putIfAbsent(candidate.getId(), candidate);
                }
            }
        }

        List<RankedRecommendation> ranked = candidateMap.values().stream()
                .map(candidate -> scoreRelatedCandidate(anchor, candidate))
                .sorted(Comparator.comparingInt(RankedRecommendation::score).reversed()
                        .thenComparing(r -> r.product().getCreatedAt(), Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(r -> r.product().getId()))
                .limit(safeLimit)
                .toList();

        return toRecommendationResponses(ranked);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductRecommendationResponse> getProductAlternatives(UUID productId, int limit) {
        Product anchor = productRepository.findWithDetailsById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (!ProductPolicy.isPubliclyAvailable(anchor)) {
            throw new ResourceNotFoundException("Product not found");
        }
        int safeLimit = clampLimit(limit, 4, 12);

        List<Product> inStockCatalog = productRepository.findAll(
                ProductSpecifications.publicCatalog(null, null, null, null, null, null, true),
                PageRequest.of(0, CATALOG_SCAN_CAP, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();

        List<RankedRecommendation> ranked = inStockCatalog.stream()
                .filter(candidate -> !candidate.getId().equals(anchor.getId()))
                .map(candidate -> scoreAlternativeCandidate(anchor, candidate))
                .sorted(Comparator.comparingInt(RankedRecommendation::score).reversed()
                        .thenComparing(r -> r.product().getPrice())
                        .thenComparing(r -> r.product().getId()))
                .limit(safeLimit)
                .toList();

        return toRecommendationResponses(ranked);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductComparisonResponse compareProducts(List<UUID> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            throw new BadRequestException("Select between 2 and 4 products to compare");
        }
        Set<UUID> distinctIds = new LinkedHashSet<>();
        for (UUID id : productIds) {
            if (id != null) {
                distinctIds.add(id);
            }
        }
        if (distinctIds.size() < 2 || distinctIds.size() > 4) {
            throw new BadRequestException("Select between 2 and 4 distinct products to compare");
        }

        List<Product> resolved = new ArrayList<>(distinctIds.size());
        for (UUID id : distinctIds) {
            Product product = productRepository.findWithDetailsById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Product not found for comparison"));
            if (!ProductPolicy.isPubliclyAvailable(product)) {
                throw new ResourceNotFoundException("Product not found for comparison");
            }
            resolved.add(product);
        }

        Map<UUID, String> images = loadImages(resolved);
        List<ProductComparisonItemResponse> items = resolved.stream()
                .map(p -> new ProductComparisonItemResponse(
                        p.getId(),
                        p.getName(),
                        p.getCategory().getName(),
                        p.getCategory().getSlug(),
                        p.getDescription(),
                        p.getPrice(),
                        p.getUnit(),
                        "INR " + p.getPrice().setScale(2, RoundingMode.HALF_UP) + " / " + p.getUnit().name(),
                        computeNormalizedRateLabel(p.getPrice(), p.getUnit()),
                        p.getAvailableQuantity(),
                        StockStatus.fromQuantity(p.getAvailableQuantity()),
                        p.getFarmingType(),
                        p.isOrganicVerified(),
                        p.getFarmer().getFarmName(),
                        p.getFarmer().getCity(),
                        p.getFarmer().getState(),
                        p.getLocation(),
                        images.get(p.getId()),
                        p.getHarvestDate(),
                        p.getExpiryDate()))
                .toList();

        UUID lowestPriceId = resolved.stream()
                .min(Comparator.comparing(Product::getPrice).thenComparing(Product::getId))
                .map(Product::getId)
                .orElse(null);

        boolean mixedUnits = resolved.stream().map(Product::getUnit).distinct().count() > 1;
        String note = mixedUnits
                ? "Comparing verified catalog prices, stock status, units, and farm origin. Listed unit types differ across items — check unit labels carefully."
                : "Comparing verified catalog prices, stock status, farming practices, and farm origin with zero estimated ratings.";

        return new ProductComparisonResponse(items, lowestPriceId, note);
    }

    private RankedRecommendation scoreAlternativeCandidate(Product anchor, Product candidate) {
        RankedRecommendation base = scoreRelatedCandidate(anchor, candidate);
        int score = base.score() + 40;
        boolean sameCategory = candidate.getCategory().getId().equals(anchor.getCategory().getId());
        if (sameCategory) {
            score += 35;
        }
        if (candidate.getPrice().compareTo(anchor.getPrice()) <= 0) {
            score += 12;
        }
        String badge = candidate.isOrganicVerified() ? "Organic Alternative" : "In-Stock Alternative";
        String reason = sameCategory
                ? "In-stock alternative in " + candidate.getCategory().getName() + " from " + candidate.getFarmer().getFarmName()
                : "Available in-stock substitute from " + candidate.getFarmer().getFarmName();
        return new RankedRecommendation(candidate, score, reason, badge);
    }

    private String computeNormalizedRateLabel(BigDecimal price, MeasurementUnit unit) {
        if (price == null || unit == null) {
            return null;
        }
        return switch (unit) {
            case KG -> "INR " + price.setScale(2, RoundingMode.HALF_UP) + " / KG";
            case GRAM -> "INR " + price.multiply(new BigDecimal("1000")).setScale(2, RoundingMode.HALF_UP) + " / KG (computed)";
            case LITRE -> "INR " + price.setScale(2, RoundingMode.HALF_UP) + " / LITRE";
            default -> null;
        };
    }

    @Override
    @Transactional(readOnly = true)
    public TrendingDiscoveryResponse getTrendingProducts(int limit) {
        int safeLimit = clampLimit(limit, 8, 20);
        List<Product> candidates = loadPublicInStockPreferredCandidates();
        Map<UUID, PrivacySafePopularity> activityMap = activitySupport.loadPrivacySafePopularity();

        boolean popularityActive = activityMap.values().stream()
                .anyMatch(PrivacySafePopularity::popularityQualified);

        List<RankedRecommendation> ranked = candidates.stream()
                .map(product -> scoreTrendingCandidate(product, activityMap.getOrDefault(
                        product.getId(), PrivacySafePopularity.SUPPRESSED)))
                .sorted(Comparator.comparingInt(RankedRecommendation::score).reversed()
                        .thenComparing(r -> r.product().getCreatedAt(), Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(r -> r.product().getId()))
                .limit(safeLimit)
                .toList();

        return new TrendingDiscoveryResponse(popularityActive, toRecommendationResponses(ranked));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductRecommendationResponse> getConsumerRecommendations(UUID consumerUserId, int limit) {
        int safeLimit = clampLimit(limit, 8, 20);

        Instant now = Instant.now();
        Optional<UserContextPreference> activePref = preferenceRepository
                .findByUserIdAndContextScopeAndExpiresAtAfter(
                        consumerUserId, MekoContextScope.CONSUMER_ASSISTANT, now);

        ConsumerProfileSignals signals = buildConsumerSignals(consumerUserId, activePref.orElse(null));
        Set<UUID> inCartIds = cartItemRepository != null
                ? new LinkedHashSet<>(cartItemRepository.findProductIdsByUserId(consumerUserId))
                : Set.of();

        List<Product> inStockCandidates = productRepository.findAll(
                ProductSpecifications.publicCatalog(null, null, null, null, null, null, true),
                PageRequest.of(0, CATALOG_SCAN_CAP, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();
        List<Product> candidates = inStockCandidates.stream()
                .filter(p -> !inCartIds.contains(p.getId()))
                .toList();
        if (candidates.size() < safeLimit) {
            candidates = inStockCandidates;
        }
        Map<UUID, PrivacySafePopularity> activityMap = activitySupport.loadPrivacySafePopularity();

        List<RankedRecommendation> ranked = candidates.stream()
                .map(product -> scorePersonalCandidate(
                        product,
                        signals,
                        activityMap.getOrDefault(product.getId(), PrivacySafePopularity.SUPPRESSED)))
                .sorted(Comparator.comparingInt(RankedRecommendation::score).reversed()
                        .thenComparing(r -> r.product().getCreatedAt(), Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(r -> r.product().getId()))
                .limit(safeLimit)
                .toList();

        return toRecommendationResponses(ranked);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PublicProductSummaryResponse> recommendForAssistant(
            UUID consumerUserId,
            String prompt,
            List<String> contextTexts,
            ConsumerContextResponse structuredContext,
            int limit) {
        int safeLimit = clampLimit(limit, 4, 12);
        String cleanedPrompt = PromptSafetySupport.cleanUserInput(prompt, 300);
        ProductSearchSupport.ShoppingIntent intent = ProductSearchSupport.extractShoppingIntent(cleanedPrompt);
        String normalizedPrompt = intent.cleanedQuery() != null
                ? ProductSearchSupport.normalizeAndValidateSearch(
                        PromptSafetySupport.cleanUserInput(intent.cleanedQuery(), ProductSearchSupport.MAX_SEARCH_LENGTH))
                : null;
        List<String> queryTokens = intent.tokens();

        List<Product> candidates = productRepository.findAll(
                ProductSpecifications.publicCatalog(
                        null, null, null,
                        intent.minPrice(), intent.maxPrice(), intent.farmingType(), true),
                PageRequest.of(0, CATALOG_SCAN_CAP, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();

        if (candidates.isEmpty()) {
            return List.of();
        }

        Optional<UserContextPreference> activePref = consumerUserId == null
                ? Optional.empty()
                : preferenceRepository.findByUserIdAndContextScopeAndExpiresAtAfter(
                        consumerUserId, MekoContextScope.CONSUMER_ASSISTANT, Instant.now());

        ConsumerProfileSignals signals = buildConsumerSignalsFromContext(
                consumerUserId, activePref.orElse(null), structuredContext, contextTexts, cleanedPrompt);

        boolean multiItemIntent = "COMPARE".equals(intent.intentMode()) || "MEAL_BASKET".equals(intent.intentMode());

        List<Product> rankedProducts = candidates.stream()
                .map(product -> scoreAssistantCandidate(product, normalizedPrompt, queryTokens, intent, signals, multiItemIntent))
                .filter(r -> queryTokens.isEmpty() || r.score() > -100)
                .sorted(Comparator.comparingInt(RankedRecommendation::score).reversed()
                        .thenComparing(r -> r.product().getCreatedAt(), Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(r -> r.product().getId()))
                .map(RankedRecommendation::product)
                .toList();

        List<Product> selected = multiItemIntent
                ? diversifySelectedProducts(rankedProducts, safeLimit)
                : rankedProducts.stream().limit(safeLimit).toList();

        Map<UUID, String> images = loadImages(selected);
        return selected.stream()
                .map(p -> publicProductMapper.toSummary(p, images.get(p.getId())))
                .toList();
    }

    private List<Product> diversifySelectedProducts(List<Product> ordered, int limit) {
        if (ordered.size() <= limit) {
            return ordered;
        }
        List<Product> picked = new ArrayList<>();
        Set<UUID> seenCategories = new LinkedHashSet<>();
        Set<UUID> pickedIds = new LinkedHashSet<>();
        for (Product product : ordered) {
            if (seenCategories.add(product.getCategory().getId()) && pickedIds.add(product.getId())) {
                picked.add(product);
                if (picked.size() >= limit) {
                    return picked;
                }
            }
        }
        for (Product product : ordered) {
            if (pickedIds.add(product.getId())) {
                picked.add(product);
                if (picked.size() >= limit) {
                    break;
                }
            }
        }
        return picked;
    }

    private List<Product> loadPublicInStockPreferredCandidates() {
        List<Product> inStock = productRepository.findAll(
                ProductSpecifications.publicCatalog(null, null, null, null, null, null, true),
                PageRequest.of(0, CATALOG_SCAN_CAP, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();
        if (inStock.size() >= 20) {
            return inStock;
        }
        return productRepository.findAll(
                ProductSpecifications.publicCatalog(null, null, null, null, null, null, null),
                PageRequest.of(0, CATALOG_SCAN_CAP, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();
    }

    private RankedRecommendation scoreRelatedCandidate(Product anchor, Product candidate) {
        int score = 0;
        boolean sameCategory = candidate.getCategory().getId().equals(anchor.getCategory().getId());
        boolean sameFarming = candidate.getFarmingType() == anchor.getFarmingType();
        boolean differentFarm = !candidate.getFarmer().getId().equals(anchor.getFarmer().getId());
        boolean sameFarm = !differentFarm;
        boolean inStock = candidate.getAvailableQuantity() != null
                && candidate.getAvailableQuantity().compareTo(BigDecimal.ZERO) > 0;

        score += inStock ? 30 : -45;
        if (sameCategory) {
            score += 55;
        }
        if (sameFarming) {
            score += 22;
        } else if (candidate.getFarmingType() == FarmingType.ORGANIC) {
            score += 14;
        }
        if (differentFarm) {
            score += 10;
        }
        if (isWithinSimilarPriceBand(anchor.getPrice(), candidate.getPrice())) {
            score += 12;
        }
        if (candidate.isOrganicVerified()) {
            score += 5;
        }

        String reason;
        String badge;
        if (sameCategory && sameFarming && differentFarm) {
            reason = "Same category · Alternative farm";
            badge = candidate.getFarmingType() == FarmingType.ORGANIC ? "Organic Match" : "Alternative Farm";
        } else if (sameCategory && candidate.getFarmingType() == FarmingType.ORGANIC
                && anchor.getFarmingType() != FarmingType.ORGANIC) {
            reason = "Organic alternative in " + candidate.getCategory().getName();
            badge = "Organic Upgrade";
        } else if (sameCategory) {
            reason = "Similar produce in " + candidate.getCategory().getName();
            badge = "Related";
        } else if (sameFarm) {
            reason = "More from " + candidate.getFarmer().getFarmName();
            badge = "Same Farm";
        } else {
            reason = "Fresh seasonal alternative";
            badge = "Discover";
        }
        return new RankedRecommendation(candidate, score, reason, badge);
    }

    private RankedRecommendation scoreTrendingCandidate(Product product, PrivacySafePopularity pop) {
        boolean inStock = product.getAvailableQuantity() != null
                && product.getAvailableQuantity().compareTo(BigDecimal.ZERO) > 0;
        int score = inStock ? 40 : -50;
        if (pop.popularityQualified()) {
            score += (int) Math.min(pop.safeScore() * 10L, 500L);
        }
        if (pop.topRatedQualified()) {
            score += (int) Math.round(pop.safeAvgRating() * 15.0);
        }
        if (product.isOrganicVerified()) {
            score += 10;
        }

        String badge = null;
        String reason;
        if (pop.popularityQualified()) {
            badge = "Popular";
            reason = "Popular across marketplace shoppers";
        } else if (pop.topRatedQualified()) {
            badge = "Top Rated";
            reason = "Well-rated verified produce";
        } else if (product.isOrganicVerified()) {
            reason = "Verified organic harvest";
        } else {
            reason = "Fresh in-stock harvest";
        }
        return new RankedRecommendation(product, score, reason, badge);
    }

    private RankedRecommendation scorePersonalCandidate(
            Product product,
            ConsumerProfileSignals signals,
            PrivacySafePopularity pop) {
        boolean inStock = product.getAvailableQuantity() != null
                && product.getAvailableQuantity().compareTo(BigDecimal.ZERO) > 0;
        int score = inStock ? 30 : -60;

        String primaryReason = null;
        String badge = null;

        if (signals.farmingPreference() == ContextFarmingPreference.ORGANIC
                || signals.farmingPreference() == ContextFarmingPreference.NATURAL) {
            if (product.getFarmingType() == FarmingType.ORGANIC || product.isOrganicVerified()) {
                score += 45;
                primaryReason = "Matches your Organic preference";
                badge = "Organic Pick";
            }
        } else if (signals.farmingPreference() == ContextFarmingPreference.CONVENTIONAL
                && product.getFarmingType() == FarmingType.CONVENTIONAL) {
            score += 40;
            primaryReason = "Matches your Conventional preference";
            badge = "Preference Match";
        }

        String catLower = product.getCategory().getName().toLowerCase(Locale.ROOT);
        String slugLower = product.getCategory().getSlug().toLowerCase(Locale.ROOT);
        if (matchesCategorySet(catLower, slugLower, signals.preferredCategories())) {
            score += 38;
            if (primaryReason == null) {
                primaryReason = "From your preferred categories";
                badge = "For You";
            }
        }
        if (matchesCategorySet(catLower, slugLower, signals.wishlistCategories())) {
            score += 28;
            if (primaryReason == null) {
                primaryReason = "Inspired by your wishlist";
                badge = "Saved Taste";
            }
        }
        if (matchesCategorySet(catLower, slugLower, signals.orderedCategories())) {
            score += 24;
            if (primaryReason == null) {
                primaryReason = "Based on your order history";
                badge = "Reorder Idea";
            }
        }

        if (signals.budgetBand() == ContextBudgetBand.VALUE
                && product.getPrice().compareTo(VALUE_MAX_PRICE) <= 0) {
            score += 18;
            if (primaryReason == null) {
                primaryReason = "Fits your Value budget";
                badge = "Value Pick";
            }
        } else if (signals.budgetBand() == ContextBudgetBand.PREMIUM && product.isOrganicVerified()) {
            score += 16;
            if (primaryReason == null) {
                primaryReason = "Verified premium harvest";
                badge = "Premium Pick";
            }
        }

        if (!signals.preferredUnits().isEmpty()
                && signals.preferredUnits().contains(product.getUnit().name())) {
            score += 10;
        }
        if (!signals.qualityTags().isEmpty()) {
            String hay = (product.getName() + " " + safeLower(product.getDescription())).toLowerCase(Locale.ROOT);
            for (String tag : signals.qualityTags()) {
                if (hay.contains(tag)) {
                    score += 12;
                    if (primaryReason == null) {
                        primaryReason = "Matches your quality preferences";
                        badge = "Quality Match";
                    }
                    break;
                }
            }
        }

        if (pop.popularityQualified()) {
            score += (int) Math.min(pop.safeScore(), 25L);
            if (primaryReason == null) {
                primaryReason = "Popular across marketplace shoppers";
                badge = "Popular";
            }
        }
        if (product.isOrganicVerified()) {
            score += 6;
        }

        if (primaryReason == null) {
            primaryReason = product.isOrganicVerified() ? "Verified organic harvest" : "Fresh in-stock harvest";
        }
        return new RankedRecommendation(product, score, primaryReason, badge);
    }

    private RankedRecommendation scoreAssistantCandidate(
            Product product,
            String normalizedPrompt,
            List<String> queryTokens,
            ProductSearchSupport.ShoppingIntent intent,
            ConsumerProfileSignals signals,
            boolean multiItemIntent) {
        RankedRecommendation base = scorePersonalCandidate(product, signals, PrivacySafePopularity.SUPPRESSED);
        int score = base.score();
        if (intent.locationHint() != null && !intent.locationHint().isBlank()) {
            String locHay = (safeLower(product.getLocation()) + " "
                    + safeLower(product.getFarmer().getCity()) + " "
                    + safeLower(product.getFarmer().getState()));
            if (locHay.contains(intent.locationHint())) {
                score += 65;
            }
        }
        if (!queryTokens.isEmpty()) {
            if (multiItemIntent) {
                int tokenMatches = 0;
                for (String token : queryTokens) {
                    ProductSearchSupport.SearchScore singleScore = ProductSearchSupport.scoreProduct(
                            product, token, List.of(token), true);
                    if (singleScore.score() > 0) {
                        tokenMatches++;
                        score += singleScore.score() * 4;
                    }
                }
                if (tokenMatches == 0) {
                    score -= 150;
                }
            } else {
                ProductSearchSupport.SearchScore searchScore = ProductSearchSupport.scoreProduct(
                        product, normalizedPrompt != null ? normalizedPrompt : "", queryTokens, true);
                if (searchScore.score() > 0) {
                    score += searchScore.score() * 3;
                } else if (intent.maxPrice() == null && intent.minPrice() == null && intent.locationHint() == null) {
                    score -= 40;
                }
            }
        }
        return new RankedRecommendation(product, score, base.reason(), base.badge());
    }

    private ConsumerProfileSignals buildConsumerSignals(UUID consumerUserId, UserContextPreference pref) {
        Set<String> preferredCats = pref != null ? parseCsvLower(pref.getPreferredCategories()) : Set.of();
        Set<String> preferredUnits = pref != null ? parseCsvUpper(pref.getPreferredUnits()) : Set.of();
        Set<String> qualityTags = pref != null ? parseCsvLower(pref.getQualityTags()) : Set.of();
        ContextFarmingPreference farmingPref = pref != null
                ? pref.getFarmingPreference() : ContextFarmingPreference.ANY;
        ContextBudgetBand budgetBand = pref != null ? pref.getBudgetBand() : ContextBudgetBand.STANDARD;

        Set<String> orderedCats = toLowerSet(
                orderItemRepository.findOrderedCategoryNamesByUserId(consumerUserId, OrderStatus.CANCELLED));
        Set<String> wishlistCats = toLowerSet(
                wishlistItemRepository.findPreferredCategoryNamesByUserId(consumerUserId));

        return new ConsumerProfileSignals(
                farmingPref, budgetBand, preferredCats, preferredUnits, qualityTags, orderedCats, wishlistCats);
    }

    private ConsumerProfileSignals buildConsumerSignalsFromContext(
            UUID consumerUserId,
            UserContextPreference activePref,
            ConsumerContextResponse structured,
            List<String> contextTexts,
            String prompt) {
        ContextFarmingPreference farmingPref = ContextFarmingPreference.ANY;
        ContextBudgetBand budgetBand = ContextBudgetBand.STANDARD;
        Set<String> preferredCats = new LinkedHashSet<>();
        Set<String> preferredUnits = new LinkedHashSet<>();
        Set<String> qualityTags = new LinkedHashSet<>();

        if (activePref != null) {
            farmingPref = activePref.getFarmingPreference();
            budgetBand = activePref.getBudgetBand();
            preferredCats.addAll(parseCsvLower(activePref.getPreferredCategories()));
            preferredUnits.addAll(parseCsvUpper(activePref.getPreferredUnits()));
            qualityTags.addAll(parseCsvLower(activePref.getQualityTags()));
        } else if (structured != null && structured.hasSavedContext()) {
            try {
                farmingPref = ContextFarmingPreference.valueOf(structured.farmingPreference());
            } catch (Exception ignored) {
            }
            try {
                budgetBand = ContextBudgetBand.valueOf(structured.budgetBand());
            } catch (Exception ignored) {
            }
            if (structured.preferredCategories() != null) {
                preferredCats.addAll(toLowerSet(structured.preferredCategories()));
            }
            if (structured.preferredUnits() != null) {
                structured.preferredUnits().forEach(u -> preferredUnits.add(u.trim().toUpperCase(Locale.ROOT)));
            }
            if (structured.qualityTags() != null) {
                qualityTags.addAll(toLowerSet(structured.qualityTags()));
            }
        }

        String combinedText = ((prompt == null ? "" : prompt) + " " + String.join(" ", contextTexts))
                .toLowerCase(Locale.ROOT);
        if (farmingPref == ContextFarmingPreference.ANY && combinedText.contains("organic")) {
            farmingPref = ContextFarmingPreference.ORGANIC;
        }

        Set<String> orderedCats = consumerUserId == null ? Set.of()
                : toLowerSet(orderItemRepository.findOrderedCategoryNamesByUserId(consumerUserId, OrderStatus.CANCELLED));
        Set<String> wishlistCats = consumerUserId == null ? Set.of()
                : toLowerSet(wishlistItemRepository.findPreferredCategoryNamesByUserId(consumerUserId));

        return new ConsumerProfileSignals(
                farmingPref, budgetBand, preferredCats, preferredUnits, qualityTags, orderedCats, wishlistCats);
    }

    private List<ProductRecommendationResponse> toRecommendationResponses(List<RankedRecommendation> ranked) {
        Map<UUID, String> images = loadImages(ranked.stream().map(RankedRecommendation::product).toList());
        return ranked.stream()
                .map(r -> new ProductRecommendationResponse(
                        publicProductMapper.toSummary(r.product(), images.get(r.product().getId())),
                        r.reason(),
                        r.badge()))
                .toList();
    }

    private Map<UUID, String> loadImages(List<Product> products) {
        List<UUID> ids = products.stream().map(Product::getId).toList();
        return ProductPolicy.loadPrimaryImageUrls(productImageRepository, ids);
    }

    private ProductSuggestionItemResponse toSuggestionItem(
            ScoredProduct scored, List<String> tokens, String imageUrl) {
        Product p = scored.product();
        String matchType;
        if (scored.score().fuzzyMatched()) {
            matchType = "FUZZY";
        } else if (tokens.stream().anyMatch(t ->
                ProductSearchSupport.matchesFarmingTypeToken(t, p.getFarmingType()))) {
            matchType = "FARMING_TYPE";
        } else if (tokens.stream().anyMatch(t ->
                p.getCategory().getName().toLowerCase(Locale.ROOT).contains(t))) {
            matchType = "CATEGORY";
        } else {
            matchType = "PRODUCT";
        }
        return new ProductSuggestionItemResponse(
                p.getId(),
                p.getName(),
                p.getCategory().getName(),
                p.getCategory().getSlug(),
                p.getFarmingType(),
                p.getPrice(),
                p.getUnit(),
                StockStatus.fromQuantity(p.getAvailableQuantity()),
                imageUrl,
                matchType);
    }

    private Comparator<ScoredProduct> byRelevanceComparator() {
        return Comparator.comparingInt((ScoredProduct item) -> item.score().score()).reversed()
                .thenComparing(item -> item.product().getCreatedAt(), Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(item -> item.product().getId());
    }

    private boolean matchesAllTokens(String name, String slug, List<String> tokens) {
        String hay = (safeLower(name) + " " + safeLower(slug));
        return tokens.stream().allMatch(hay::contains);
    }

    private boolean isWithinSimilarPriceBand(BigDecimal anchorPrice, BigDecimal candidatePrice) {
        if (anchorPrice == null || candidatePrice == null || anchorPrice.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        BigDecimal low = anchorPrice.multiply(new BigDecimal("0.65"));
        BigDecimal high = anchorPrice.multiply(new BigDecimal("1.35"));
        return candidatePrice.compareTo(low) >= 0 && candidatePrice.compareTo(high) <= 0;
    }

    private boolean matchesCategorySet(String catLower, String slugLower, Set<String> targets) {
        if (targets.isEmpty()) {
            return false;
        }
        for (String t : targets) {
            if (catLower.equals(t) || slugLower.equals(t) || catLower.contains(t) || t.contains(catLower)) {
                return true;
            }
        }
        return false;
    }

    private Set<String> parseCsvLower(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.of();
        }
        Set<String> set = new LinkedHashSet<>();
        Arrays.stream(csv.split(","))
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty())
                .forEach(set::add);
        return set;
    }

    private Set<String> parseCsvUpper(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.of();
        }
        Set<String> set = new LinkedHashSet<>();
        Arrays.stream(csv.split(","))
                .map(s -> s.trim().toUpperCase(Locale.ROOT))
                .filter(s -> !s.isEmpty())
                .forEach(set::add);
        return set;
    }

    private Set<String> toLowerSet(List<String> values) {
        if (values == null || values.isEmpty()) {
            return Set.of();
        }
        Set<String> set = new LinkedHashSet<>();
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                set.add(v.trim().toLowerCase(Locale.ROOT));
            }
        }
        return set;
    }

    private String safeLower(String val) {
        return val == null ? "" : val.toLowerCase(Locale.ROOT);
    }

    private int clampLimit(int limit, int defaultVal, int maxVal) {
        if (limit <= 0) {
            return defaultVal;
        }
        return Math.min(limit, maxVal);
    }

    private record ConsumerProfileSignals(
            ContextFarmingPreference farmingPreference,
            ContextBudgetBand budgetBand,
            Set<String> preferredCategories,
            Set<String> preferredUnits,
            Set<String> qualityTags,
            Set<String> orderedCategories,
            Set<String> wishlistCategories) {
    }

    private record RankedRecommendation(Product product, int score, String reason, String badge) {
    }
}
