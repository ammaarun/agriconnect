package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.ConsumerContextResponse;
import com.agriconnect.backend.dto.FarmerContextResponse;
import com.agriconnect.backend.dto.UpdateConsumerContextRequest;
import com.agriconnect.backend.dto.UpdateFarmerContextRequest;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.MekoContextLink;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.entity.UserContextPreference;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.ContextBudgetBand;
import com.agriconnect.backend.enums.ContextFarmingPreference;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.MekoArtifactScope;
import com.agriconnect.backend.enums.MekoContextScope;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.MekoContextLinkRepository;
import com.agriconnect.backend.repository.OrderItemRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserContextPreferenceRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.repository.WishlistItemRepository;
import com.agriconnect.backend.service.ContextIdentityService;
import com.agriconnect.backend.service.MekoArtifactLifecycleService;
import com.agriconnect.backend.service.PiiSanitizerService;
import com.agriconnect.backend.service.UserContextService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class UserContextServiceImpl implements UserContextService {

    private static final BigDecimal LOW_STOCK_THRESHOLD = new BigDecimal("10");

    private final UserRepository userRepository;
    private final FarmerProfileRepository farmerProfileRepository;
    private final UserContextPreferenceRepository preferenceRepository;
    private final MekoContextLinkRepository contextLinkRepository;
    private final OrderItemRepository orderItemRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final ProductRepository productRepository;
    private final ContextIdentityService contextIdentityService;
    private final MekoArtifactLifecycleService artifactLifecycleService;
    private final PiiSanitizerService piiSanitizerService;
    private final int ttlDays;

    public UserContextServiceImpl(
            UserRepository userRepository,
            FarmerProfileRepository farmerProfileRepository,
            UserContextPreferenceRepository preferenceRepository,
            MekoContextLinkRepository contextLinkRepository,
            OrderItemRepository orderItemRepository,
            WishlistItemRepository wishlistItemRepository,
            ProductRepository productRepository,
            ContextIdentityService contextIdentityService,
            MekoArtifactLifecycleService artifactLifecycleService,
            PiiSanitizerService piiSanitizerService,
            @Value("${app.meko.lifecycle.ttl-days:90}") int ttlDays) {
        this.userRepository = userRepository;
        this.farmerProfileRepository = farmerProfileRepository;
        this.preferenceRepository = preferenceRepository;
        this.contextLinkRepository = contextLinkRepository;
        this.orderItemRepository = orderItemRepository;
        this.wishlistItemRepository = wishlistItemRepository;
        this.productRepository = productRepository;
        this.contextIdentityService = contextIdentityService;
        this.artifactLifecycleService = artifactLifecycleService;
        this.piiSanitizerService = piiSanitizerService;
        this.ttlDays = Math.max(1, ttlDays);
    }

    @Override
    @Transactional
    public ConsumerContextResponse getConsumerContext(UUID consumerUserId) {
        userRepository.findById(consumerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Consumer user not found"));
        Instant now = Instant.now();
        Optional<UserContextPreference> existing = preferenceRepository.findByUserIdAndContextScope(
                consumerUserId, MekoContextScope.CONSUMER_ASSISTANT);
        if (existing.isPresent() && existing.get().getExpiresAt().isBefore(now)) {
            preferenceRepository.delete(existing.get());
            existing = Optional.empty();
        }
        List<String> affinities = loadPostgresAffinities(consumerUserId);
        return existing
                .map(pref -> toConsumerResponse(pref, affinities))
                .orElseGet(() -> emptyConsumerResponse(affinities));
    }

    @Override
    @Transactional
    public ConsumerContextResponse updateConsumerContext(UUID consumerUserId, UpdateConsumerContextRequest request) {
        User consumer = userRepository.findById(consumerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Consumer user not found"));

        Instant now = Instant.now();
        UserContextPreference pref = preferenceRepository.findByUserIdAndContextScope(
                        consumerUserId, MekoContextScope.CONSUMER_ASSISTANT)
                .orElseGet(() -> newPreference(consumer, MekoContextScope.CONSUMER_ASSISTANT, now));

        if (pref.getExpiresAt() != null && pref.getExpiresAt().isBefore(now)) {
            pref.setVersion(1);
        } else if (pref.getId() != null) {
            pref.setVersion(pref.getVersion() + 1);
        }

        pref.setFarmingPreference(request.farmingPreference() != null
                ? request.farmingPreference() : ContextFarmingPreference.ANY);
        pref.setBudgetBand(request.budgetBand() != null
                ? request.budgetBand() : ContextBudgetBand.STANDARD);
        pref.setPreferredCategories(sanitizeBoundedCsv(request.preferredCategories(), 500));
        pref.setPreferredUnits(validateAndJoinUnits(request.preferredUnits()));
        pref.setQualityTags(sanitizeBoundedCsv(request.qualityTags(), 300));
        pref.setSanitizedNote(sanitizeNullableNote(request.note(), 300));
        pref.setOpaqueAgentKey(null);
        pref.setExpiresAt(now.plus(ttlDays, ChronoUnit.DAYS));

        UserContextPreference saved = preferenceRepository.saveAndFlush(pref);
        return toConsumerResponse(saved, loadPostgresAffinities(consumerUserId));
    }

    @Override
    @Transactional
    public Optional<UserContextPreference> recordConsumerChatPreferenceNote(UUID consumerUserId,
                                                                            String rawPreferenceNote) {
        if (rawPreferenceNote == null || rawPreferenceNote.isBlank()) {
            return Optional.empty();
        }
        User consumer = userRepository.findById(consumerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Consumer user not found"));

        Instant now = Instant.now();
        UserContextPreference pref = preferenceRepository.findByUserIdAndContextScope(
                        consumerUserId, MekoContextScope.CONSUMER_ASSISTANT)
                .orElseGet(() -> newPreference(consumer, MekoContextScope.CONSUMER_ASSISTANT, now));

        if (pref.getId() != null) {
            pref.setVersion(pref.getVersion() + 1);
        }
        pref.setSanitizedNote(sanitizeNullableNote(rawPreferenceNote, 300));
        String lower = rawPreferenceNote.toLowerCase(Locale.ROOT);
        if (lower.contains("organic") && pref.getFarmingPreference() == ContextFarmingPreference.ANY) {
            pref.setFarmingPreference(ContextFarmingPreference.ORGANIC);
        } else if (lower.contains("natural") && pref.getFarmingPreference() == ContextFarmingPreference.ANY) {
            pref.setFarmingPreference(ContextFarmingPreference.NATURAL);
        }
        pref.setOpaqueAgentKey(null);
        pref.setExpiresAt(now.plus(ttlDays, ChronoUnit.DAYS));
        return Optional.of(preferenceRepository.saveAndFlush(pref));
    }

    @Override
    @Transactional
    public ConsumerContextResponse clearConsumerContext(UUID consumerUserId) {
        userRepository.findById(consumerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Consumer user not found"));
        preferenceRepository.findByUserIdAndContextScope(consumerUserId, MekoContextScope.CONSUMER_ASSISTANT)
                .ifPresent(preferenceRepository::delete);
        contextLinkRepository.findByUserIdAndContextScope(consumerUserId, MekoContextScope.CONSUMER_ASSISTANT)
                .ifPresent(link -> {
                    link.setConversationId(null);
                    contextLinkRepository.saveAndFlush(link);
                });
        return emptyConsumerResponse(loadPostgresAffinities(consumerUserId));
    }

    @Override
    @Transactional
    public FarmerContextResponse getFarmerContext(UUID farmerUserId) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
        UserContextPreference pref = getOrInitializeFarmerPreference(farmer.getUser());
        return toFarmerResponse(farmer, pref);
    }

    @Override
    @Transactional
    public FarmerContextResponse updateFarmerContext(UUID farmerUserId, UpdateFarmerContextRequest request) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
        UserContextPreference pref = getOrInitializeFarmerPreference(farmer.getUser());

        Instant now = Instant.now();
        pref.setTargetSegmentHint(sanitizeNullableNote(request.targetSegmentHint(), 200));
        pref.setMaxAcceptableDiscountPct(request.maxAcceptableDiscountPct());
        pref.setSeasonalFocus(sanitizeNullableNote(request.seasonalFocus(), 150));
        pref.setSurplusCategories(sanitizeBoundedCsv(request.surplusCategories(), 500));
        if (request.autoApplyDemandBrief() != null) {
            pref.setAutoApplyDemandBrief(request.autoApplyDemandBrief());
        }
        pref.setSanitizedNote(sanitizeNullableNote(request.note(), 300));
        pref.setVersion(pref.getVersion() + 1);
        pref.setExpiresAt(now.plus(ttlDays, ChronoUnit.DAYS));

        UserContextPreference saved = preferenceRepository.saveAndFlush(pref);
        return toFarmerResponse(farmer, saved);
    }

    @Override
    @Transactional
    public FarmerContextResponse resetFarmerContext(UUID farmerUserId) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
        UserContextPreference pref = getOrInitializeFarmerPreference(farmer.getUser());

        artifactLifecycleService.queueOwnerArtifactsForDeletion(farmerUserId, MekoArtifactScope.FARM_MARKETING);
        artifactLifecycleService.reconcileAndExpireStaleArtifacts(true);

        Instant now = Instant.now();
        int nextNonce = pref.getRotationNonce() + 1;
        pref.setRotationNonce(nextNonce);
        pref.setOpaqueAgentKey(contextIdentityService.deriveFarmerAgentKey(farmerUserId, nextNonce));
        pref.setTargetSegmentHint(null);
        pref.setMaxAcceptableDiscountPct(null);
        pref.setSeasonalFocus(null);
        pref.setSurplusCategories(null);
        pref.setSanitizedNote(null);
        pref.setAutoApplyDemandBrief(true);
        pref.setVersion(1);
        pref.setExpiresAt(now.plus(ttlDays, ChronoUnit.DAYS));

        contextLinkRepository.findByUserIdAndContextScope(farmerUserId, MekoContextScope.FARM_MARKETING)
                .ifPresent(link -> {
                    link.setConversationId(null);
                    contextLinkRepository.saveAndFlush(link);
                });

        return toFarmerResponse(farmer, preferenceRepository.saveAndFlush(pref));
    }

    @Override
    @Transactional
    public String resolveOrAssignFarmerAgentKey(UUID farmerUserId) {
        User farmerUser = userRepository.findById(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer user not found"));
        return getOrInitializeFarmerPreference(farmerUser).getOpaqueAgentKey();
    }

    private UserContextPreference getOrInitializeFarmerPreference(User farmerUser) {
        Instant now = Instant.now();
        Optional<UserContextPreference> existing = preferenceRepository.findByUserIdAndContextScope(
                farmerUser.getId(), MekoContextScope.FARM_MARKETING);
        if (existing.isPresent()) {
            UserContextPreference pref = existing.get();
            if (pref.getExpiresAt().isBefore(now)) {
                int nextNonce = pref.getRotationNonce() + 1;
                pref.setRotationNonce(nextNonce);
                pref.setOpaqueAgentKey(contextIdentityService.deriveFarmerAgentKey(farmerUser.getId(), nextNonce));
                pref.setTargetSegmentHint(null);
                pref.setMaxAcceptableDiscountPct(null);
                pref.setSeasonalFocus(null);
                pref.setSurplusCategories(null);
                pref.setSanitizedNote(null);
                pref.setVersion(1);
                pref.setExpiresAt(now.plus(ttlDays, ChronoUnit.DAYS));
                return preferenceRepository.saveAndFlush(pref);
            }
            if (pref.getOpaqueAgentKey() == null || pref.getOpaqueAgentKey().isBlank()) {
                pref.setOpaqueAgentKey(contextIdentityService.deriveFarmerAgentKey(
                        farmerUser.getId(), pref.getRotationNonce()));
                return preferenceRepository.saveAndFlush(pref);
            }
            return pref;
        }
        UserContextPreference created = newPreference(farmerUser, MekoContextScope.FARM_MARKETING, now);
        created.setOpaqueAgentKey(contextIdentityService.deriveFarmerAgentKey(farmerUser.getId(), 1));
        return preferenceRepository.saveAndFlush(created);
    }

    private UserContextPreference newPreference(User user, MekoContextScope scope, Instant now) {
        UserContextPreference pref = new UserContextPreference();
        pref.setUser(user);
        pref.setContextScope(scope);
        pref.setExpiresAt(now.plus(ttlDays, ChronoUnit.DAYS));
        return pref;
    }

    private List<String> loadPostgresAffinities(UUID consumerUserId) {
        Set<String> prefs = new LinkedHashSet<>();
        wishlistItemRepository.findPreferredCategoryNamesByUserId(consumerUserId)
                .forEach(cat -> prefs.add("Wishlist affinity (PostgreSQL): " + cat));
        orderItemRepository.findOrderedCategoryNamesByUserId(consumerUserId, OrderStatus.CANCELLED)
                .forEach(cat -> prefs.add("Past order affinity (PostgreSQL): " + cat));
        return List.copyOf(prefs);
    }

    private ConsumerContextResponse toConsumerResponse(UserContextPreference pref, List<String> affinities) {
        return new ConsumerContextResponse(
                true,
                pref.getFarmingPreference().name(),
                pref.getBudgetBand().name(),
                splitCsv(pref.getPreferredCategories()),
                splitCsv(pref.getPreferredUnits()),
                splitCsv(pref.getQualityTags()),
                pref.getSanitizedNote(),
                affinities,
                pref.getVersion(),
                pref.getUpdatedAt(),
                pref.getExpiresAt(),
                true);
    }

    private ConsumerContextResponse emptyConsumerResponse(List<String> affinities) {
        return new ConsumerContextResponse(
                false,
                ContextFarmingPreference.ANY.name(),
                ContextBudgetBand.STANDARD.name(),
                List.of(),
                List.of(),
                List.of(),
                null,
                affinities,
                0,
                null,
                null,
                true);
    }

    private FarmerContextResponse toFarmerResponse(FarmerProfile farmer, UserContextPreference pref) {
        long activeApproved = productRepository.countByFarmerIdAndApprovalStatusAndActiveTrue(
                farmer.getId(), ApprovalStatus.APPROVED);
        long lowStock = productRepository.countByFarmerIdAndActiveTrueAndAvailableQuantityLessThanEqual(
                farmer.getId(), LOW_STOCK_THRESHOLD);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        long expiringSoon = productRepository.countByFarmerIdAndActiveTrueAndExpiryDateBetween(
                farmer.getId(), today, today.plusDays(7));
        List<String> topCats = productRepository.findTopCategoryNamesByFarmerId(
                        farmer.getId(), ApprovalStatus.APPROVED)
                .stream()
                .limit(5)
                .toList();

        String coarseRegion = formatCoarseRegion(farmer.getDistrict(), farmer.getState());
        return new FarmerContextResponse(
                pref.getOpaqueAgentKey(),
                coarseRegion,
                activeApproved,
                lowStock,
                expiringSoon,
                topCats,
                pref.getTargetSegmentHint(),
                pref.getMaxAcceptableDiscountPct(),
                pref.getSeasonalFocus(),
                splitCsv(pref.getSurplusCategories()),
                pref.isAutoApplyDemandBrief(),
                pref.getSanitizedNote(),
                pref.getVersion(),
                pref.getRotationNonce(),
                pref.getExpiresAt());
    }

    private String formatCoarseRegion(String district, String state) {
        String cleanDistrict = district != null ? piiSanitizerService.sanitize(district.trim()) : "";
        String cleanState = state != null ? piiSanitizerService.sanitize(state.trim()) : "";
        if (!cleanDistrict.isBlank() && !cleanState.isBlank()) {
            return cleanDistrict + ", " + cleanState;
        }
        return !cleanState.isBlank() ? cleanState : "Unspecified region";
    }

    private String sanitizeNullableNote(String raw, int maxLen) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String sanitized = piiSanitizerService.sanitize(raw.trim());
        return sanitized.length() > maxLen ? sanitized.substring(0, maxLen) : sanitized;
    }

    private String sanitizeBoundedCsv(List<String> values, int maxLen) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        Set<String> cleaned = new LinkedHashSet<>();
        for (String val : values) {
            if (val == null || val.isBlank()) {
                continue;
            }
            String token = piiSanitizerService.sanitize(val.replace(",", " ").trim());
            if (!token.isBlank()) {
                cleaned.add(token);
            }
        }
        if (cleaned.isEmpty()) {
            return null;
        }
        String joined = String.join(",", cleaned);
        return joined.length() > maxLen ? joined.substring(0, maxLen) : joined;
    }

    private String validateAndJoinUnits(List<String> units) {
        if (units == null || units.isEmpty()) {
            return null;
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String u : units) {
            if (u == null || u.isBlank()) {
                continue;
            }
            try {
                MeasurementUnit parsed = MeasurementUnit.valueOf(u.trim().toUpperCase(Locale.ROOT));
                normalized.add(parsed.name());
            } catch (IllegalArgumentException ex) {
                throw new BadRequestException("Unsupported measurement unit in context preferences: " + u);
            }
        }
        return normalized.isEmpty() ? null : String.join(",", normalized);
    }

    private List<String> splitCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .forEach(out::add);
        return List.copyOf(out);
    }
}
