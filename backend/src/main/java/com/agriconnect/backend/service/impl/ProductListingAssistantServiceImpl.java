package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.ProductListingAssistantRequest;
import com.agriconnect.backend.dto.ProductListingAssistantResponse;
import com.agriconnect.backend.dto.ProductListingAssistantResponse.CheckStatus;
import com.agriconnect.backend.dto.ProductListingAssistantResponse.ListingQualityCheck;
import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.service.PiiSanitizerService;
import com.agriconnect.backend.service.ProductListingAssistantService;
import com.agriconnect.backend.util.PromptSafetySupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Advisory Product Listing Assistant that audits listing quality and drafts
 * farmer-reviewed improvements without inventing unverified claims or persisting changes.
 */
@Service
public class ProductListingAssistantServiceImpl implements ProductListingAssistantService {

    private static final Map<String, Set<String>> CATEGORY_KEYWORD_HINTS = Map.of(
            "vegetables", Set.of("tomato", "potato", "onion", "spinach", "carrot", "okra", "brinjal", "cabbage", "greens", "chilli"),
            "fruits", Set.of("mango", "banana", "apple", "papaya", "guava", "pomegranate", "orange", "grape", "melon"),
            "rice", Set.of("rice", "basmati", "sona masoori", "paddy", "brown rice"),
            "wheat", Set.of("wheat", "atta", "flour", "emmer", "khapli"),
            "millets", Set.of("millet", "ragi", "jowar", "bajra", "foxtail", "barnyard", "barley", "maize", "grain"),
            "pulses", Set.of("dal", "lentil", "chickpea", "gram", "moong", "toor", "urad", "bean", "rajma"),
            "dairy", Set.of("milk", "ghee", "curd", "paneer", "butter", "buttermilk", "cheese"),
            "honey", Set.of("honey", "wildflower", "multiflora", "forest honey"),
            "spices", Set.of("turmeric", "pepper", "cardamom", "cumin", "coriander", "ginger", "garlic", "clove", "masala")
    );

    private static final Set<String> KEYWORD_STOP_WORDS = Set.of(
            "the", "and", "for", "with", "from", "fresh", "farm", "good", "best", "pure", "pack", "unit"
    );

    private final FarmerProfileRepository farmerProfileRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final CategoryRepository categoryRepository;
    private final GeminiAdvisoryClient geminiClient;
    private final PiiSanitizerService piiSanitizerService;
    private final TransactionOperations readTx;
    private final Clock clock;

    private record ListingSnapshot(
            String name,
            String description,
            UUID categoryId,
            String categoryName,
            FarmingType farmingType,
            boolean organicVerified,
            MeasurementUnit unit,
            String location,
            long imageCount,
            List<Category> activeCategories
    ) {
    }

    private record CategorySuggestion(UUID id, String name, String reason) {
    }

    @Autowired
    public ProductListingAssistantServiceImpl(
            FarmerProfileRepository farmerProfileRepository,
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            CategoryRepository categoryRepository,
            GeminiAdvisoryClient geminiClient,
            PiiSanitizerService piiSanitizerService,
            PlatformTransactionManager transactionManager) {
        this(
                farmerProfileRepository,
                productRepository,
                productImageRepository,
                categoryRepository,
                geminiClient,
                piiSanitizerService,
                buildReadTemplate(transactionManager),
                Clock.systemUTC());
    }

    public ProductListingAssistantServiceImpl(
            FarmerProfileRepository farmerProfileRepository,
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            CategoryRepository categoryRepository,
            GeminiAdvisoryClient geminiClient,
            PiiSanitizerService piiSanitizerService,
            TransactionOperations readTx,
            Clock clock) {
        this.farmerProfileRepository = farmerProfileRepository;
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.categoryRepository = categoryRepository;
        this.geminiClient = geminiClient;
        this.piiSanitizerService = piiSanitizerService;
        this.readTx = readTx != null ? readTx : TransactionOperations.withoutTransaction();
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Override
    public ProductListingAssistantResponse analyzeAndSuggest(UUID farmerUserId,
                                                             ProductListingAssistantRequest request) {
        Instant now = Instant.now(clock);
        ListingSnapshot snapshot = readTx.execute(status -> loadSnapshot(farmerUserId, request));
        if (snapshot == null) {
            throw new ResourceNotFoundException("Farmer profile not found");
        }

        if (snapshot.name().isBlank() && snapshot.description().isBlank()) {
            throw new BadRequestException("Provide at least a product name or description to analyze");
        }
        if (PromptSafetySupport.containsPromptInjection(snapshot.name() + " " + snapshot.description())) {
            throw new BadRequestException("Listing input contains disallowed instruction text");
        }

        List<ListingQualityCheck> checks = new ArrayList<>();
        int score = evaluateQuality(snapshot, checks);

        CategorySuggestion catSuggestion = suggestCategory(snapshot);
        String suggestedTitle = buildSuggestedTitle(snapshot);
        String deterministicDesc = buildGroundedDescription(snapshot, catSuggestion.name());
        List<String> keywords = buildGroundedKeywords(snapshot, catSuggestion.name());

        Optional<String> geminiDescription = Optional.empty();
        if (geminiClient != null && geminiClient.isConfigured()) {
            String prompt = buildGroundedRewritePrompt(snapshot, catSuggestion.name());
            geminiDescription = geminiClient.generateText(prompt)
                    .map(piiSanitizerService::sanitize)
                    .map(text -> PromptSafetySupport.cleanUserInput(text, 600))
                    .filter(text -> !text.isBlank())
                    .filter(text -> !PromptSafetySupport.containsUnverifiedClaim(text, snapshot.organicVerified()))
                    .filter(text -> respectsOriginConstraint(text, snapshot.location()));
        }

        String finalDescription = geminiDescription.orElse(deterministicDesc);
        String qualityTier = score >= 80 ? "STRONG" : (score >= 55 ? "GOOD" : "NEEDS_IMPROVEMENT");

        return new ProductListingAssistantResponse(
                score,
                qualityTier,
                checks,
                suggestedTitle,
                finalDescription,
                catSuggestion.id(),
                catSuggestion.name(),
                catSuggestion.reason(),
                keywords,
                geminiDescription.isPresent(),
                true,
                true,
                now
        );
    }

    private ListingSnapshot loadSnapshot(UUID farmerUserId, ProductListingAssistantRequest req) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(farmerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));

        List<Category> activeCategories = categoryRepository.findByActiveTrueOrderByNameAsc();

        Product ownedProduct = null;
        long persistedImageCount = 0;
        if (req.productId() != null) {
            ownedProduct = productRepository.findWithDetailsById(req.productId())
                    .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
            if (!ownedProduct.getFarmer().getId().equals(farmer.getId())) {
                throw new AccessDeniedException("You do not own this product");
            }
            persistedImageCount = productImageRepository.countByProductId(ownedProduct.getId());
        }

        String rawName = firstNonBlank(req.name(), ownedProduct != null ? ownedProduct.getName() : "");
        String rawDesc = firstNonBlank(req.description(), ownedProduct != null ? ownedProduct.getDescription() : "");
        String cleanName = piiSanitizerService.sanitize(PromptSafetySupport.cleanUserInput(rawName, 200));
        String cleanDesc = piiSanitizerService.sanitize(PromptSafetySupport.cleanUserInput(rawDesc, 2000));

        UUID categoryId = req.categoryId() != null
                ? req.categoryId()
                : (ownedProduct != null && ownedProduct.getCategory() != null ? ownedProduct.getCategory().getId() : null);

        String categoryName = activeCategories.stream()
                .filter(c -> c.getId().equals(categoryId))
                .map(Category::getName)
                .findFirst()
                .orElse(ownedProduct != null && ownedProduct.getCategory() != null
                        ? ownedProduct.getCategory().getName()
                        : "");

        FarmingType farmingType = req.farmingType() != null
                ? req.farmingType()
                : (ownedProduct != null ? ownedProduct.getFarmingType() : FarmingType.CONVENTIONAL);

        // Only trust organicVerified from persisted DB record approved by admin; drafts default false.
        boolean organicVerified = ownedProduct != null
                && ownedProduct.isOrganicVerified()
                && farmingType == FarmingType.ORGANIC;

        MeasurementUnit unit = req.unit() != null
                ? req.unit()
                : (ownedProduct != null ? ownedProduct.getUnit() : MeasurementUnit.KG);

        String rawLocation = firstNonBlank(req.location(), ownedProduct != null ? ownedProduct.getLocation() : "");
        String cleanLocation = piiSanitizerService.sanitize(PromptSafetySupport.cleanUserInput(rawLocation, 255));

        long imageCount = req.imageCount() != null ? req.imageCount() : persistedImageCount;

        return new ListingSnapshot(
                cleanName,
                cleanDesc,
                categoryId,
                categoryName,
                farmingType,
                organicVerified,
                unit,
                cleanLocation,
                imageCount,
                activeCategories
        );
    }

    private int evaluateQuality(ListingSnapshot s, List<ListingQualityCheck> checks) {
        int score = 0;

        // Title check (max 25)
        if (s.name().length() >= 8 && s.name().contains(" ")) {
            score += 25;
            checks.add(new ListingQualityCheck("Title", CheckStatus.PASS,
                    "Product title is descriptive and specific."));
        } else if (s.name().length() >= 3) {
            score += 12;
            checks.add(new ListingQualityCheck("Title", CheckStatus.IMPROVE,
                    "Add variety, grade, or pack clarity to your product title (at least 8 characters / 2 words)."));
        } else {
            checks.add(new ListingQualityCheck("Title", CheckStatus.WARN,
                    "Product title is missing or too short."));
        }

        // Description check (max 30)
        if (s.description().length() >= 60) {
            score += 30;
            checks.add(new ListingQualityCheck("Description", CheckStatus.PASS,
                    "Description provides helpful buyer context (" + s.description().length() + " chars)."));
        } else if (s.description().length() >= 25) {
            score += 15;
            checks.add(new ListingQualityCheck("Description", CheckStatus.IMPROVE,
                    "Expand description with harvest/packing unit context (currently " + s.description().length() + " chars)."));
        } else {
            checks.add(new ListingQualityCheck("Description", CheckStatus.WARN,
                    "Description is missing or very short; buyers rely on clear descriptions."));
        }

        // Category check (max 15)
        if (s.categoryId() != null && !s.categoryName().isBlank()) {
            score += 15;
            checks.add(new ListingQualityCheck("Category", CheckStatus.PASS,
                    "Mapped to active category: " + s.categoryName() + "."));
        } else {
            checks.add(new ListingQualityCheck("Category", CheckStatus.WARN,
                    "Select an active marketplace category."));
        }

        // Image check (max 20)
        if (s.imageCount() >= 2) {
            score += 20;
            checks.add(new ListingQualityCheck("Photos", CheckStatus.PASS,
                    s.imageCount() + " product photo(s) attached."));
        } else if (s.imageCount() == 1) {
            score += 12;
            checks.add(new ListingQualityCheck("Photos", CheckStatus.IMPROVE,
                    "1 photo attached; adding 1–2 extra angles helps buyer trust."));
        } else {
            checks.add(new ListingQualityCheck("Photos", CheckStatus.WARN,
                    "No product photos attached yet. Upload at least 1 primary image after saving."));
        }

        // Origin location check (max 10)
        if (!s.location().isBlank()) {
            score += 10;
            checks.add(new ListingQualityCheck("Origin Location", CheckStatus.PASS,
                    "Origin location specified (" + s.location() + ")."));
        } else {
            checks.add(new ListingQualityCheck("Origin Location", CheckStatus.IMPROVE,
                    "Optional: enter your village/district origin so consumers know where produce is grown."));
        }

        return Math.min(100, score);
    }

    private CategorySuggestion suggestCategory(ListingSnapshot s) {
        String text = (s.name() + " " + s.description()).toLowerCase(Locale.ROOT);
        Category bestMatch = null;
        int bestHits = 0;
        int currentCatHits = 0;

        for (Category cat : s.activeCategories()) {
            String slugLower = cat.getSlug() != null ? cat.getSlug().toLowerCase(Locale.ROOT) : "";
            String nameLower = cat.getName() != null ? cat.getName().toLowerCase(Locale.ROOT) : "";
            int hits = 0;
            if (!nameLower.isBlank() && text.contains(nameLower)) {
                hits += 2;
            }
            for (Map.Entry<String, Set<String>> entry : CATEGORY_KEYWORD_HINTS.entrySet()) {
                if (slugLower.contains(entry.getKey()) || nameLower.contains(entry.getKey())) {
                    for (String kw : entry.getValue()) {
                        if (text.contains(kw)) {
                            hits++;
                        }
                    }
                }
            }
            if (s.categoryId() != null && s.categoryId().equals(cat.getId())) {
                currentCatHits = hits;
            }
            if (hits > bestHits) {
                bestHits = hits;
                bestMatch = cat;
            }
        }

        if (bestMatch != null && !bestMatch.getId().equals(s.categoryId()) && bestHits > currentCatHits) {
            return new CategorySuggestion(
                    bestMatch.getId(),
                    bestMatch.getName(),
                    "Matched product keywords to existing marketplace category '" + bestMatch.getName() + "'.");
        }
        if (s.categoryId() != null && !s.categoryName().isBlank()) {
            return new CategorySuggestion(
                    s.categoryId(),
                    s.categoryName(),
                    "Current category '" + s.categoryName() + "' aligns well with this listing.");
        }
        if (bestMatch != null) {
            return new CategorySuggestion(
                    bestMatch.getId(),
                    bestMatch.getName(),
                    "Suggested category '" + bestMatch.getName() + "' based on product title keywords.");
        }
        return new CategorySuggestion(null, s.categoryName(), "Keep or choose the closest active marketplace category.");
    }

    private String buildSuggestedTitle(ListingSnapshot s) {
        String baseName = titleCase(s.name().isBlank() ? "Farm Produce" : s.name());
        String farmingPrefix = (s.farmingType() == FarmingType.ORGANIC && !baseName.toLowerCase(Locale.ROOT).contains("organic"))
                ? "Organic "
                : "";
        String candidate = farmingPrefix + baseName;
        if (!s.location().isBlank() && !candidate.toLowerCase(Locale.ROOT).contains(s.location().toLowerCase(Locale.ROOT))
                && candidate.length() + s.location().length() + 4 <= 80) {
            candidate = candidate + " - " + titleCase(s.location());
        }
        return candidate.length() > 200 ? candidate.substring(0, 200).trim() : candidate;
    }

    private String buildGroundedDescription(ListingSnapshot s, String categoryName) {
        StringBuilder sb = new StringBuilder();
        String nameLabel = s.name().isBlank() ? "Farm produce" : titleCase(s.name());
        sb.append(nameLabel);
        if (!categoryName.isBlank()) {
            sb.append(" in the ").append(categoryName).append(" category");
        }
        if (s.farmingType() == FarmingType.ORGANIC) {
            sb.append(s.organicVerified()
                    ? ", listed as verified organic produce"
                    : ", grown using organic farming practices");
        } else {
            sb.append(", grown using conventional farming practices");
        }
        if (!s.location().isBlank()) {
            sb.append(" from ").append(s.location());
        }
        sb.append(". Supplied directly by the farmer per ").append(s.unit().name()).append(".");
        if (!s.description().isBlank()) {
            sb.append(" Farmer notes: ").append(s.description());
            if (!s.description().endsWith(".") && !s.description().endsWith("!")) {
                sb.append(".");
            }
        }
        return sb.toString();
    }

    private List<String> buildGroundedKeywords(ListingSnapshot s, String categoryName) {
        Set<String> keywords = new LinkedHashSet<>();
        for (String token : (s.name() + " " + categoryName).toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (token.length() >= 3 && !KEYWORD_STOP_WORDS.contains(token)) {
                keywords.add(token);
            }
            if (keywords.size() >= 6) break;
        }
        if (s.farmingType() == FarmingType.ORGANIC) {
            keywords.add("organic");
        }
        keywords.add(s.unit().name().toLowerCase(Locale.ROOT));
        if (!s.location().isBlank()) {
            for (String token : s.location().toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
                if (token.length() >= 3) {
                    keywords.add(token);
                    break;
                }
            }
        }
        return List.copyOf(keywords);
    }

    private String buildGroundedRewritePrompt(ListingSnapshot s, String categoryName) {
        return "Write a concise, clear 2-sentence agricultural marketplace product description for the following verified inputs ONLY.\n"
                + "STRICT RULES:\n"
                + "- Do NOT invent certifications (e.g., USDA, NPOP, FSSAI), lab test claims, nutritional/vitamin/calorie claims, or unverified organic certifications.\n"
                + "- Only mention origin if origin is provided below; if origin is 'Not provided', do NOT invent any city/state.\n"
                + "- Only state verified organic if organicVerified=true; otherwise describe simply as organic-listed or conventional produce.\n"
                + "Inputs:\n"
                + "- Name: " + s.name() + "\n"
                + "- Category: " + (categoryName.isBlank() ? "Unspecified" : categoryName) + "\n"
                + "- Farming type: " + s.farmingType() + " (organicVerified=" + s.organicVerified() + ")\n"
                + "- Selling unit: " + s.unit() + "\n"
                + "- Origin: " + (s.location().isBlank() ? "Not provided" : s.location()) + "\n"
                + "- Farmer draft notes: " + (s.description().isBlank() ? "None" : s.description()) + "\n";
    }

    private static boolean respectsOriginConstraint(String generatedText, String origin) {
        if (!origin.isBlank()) {
            return true;
        }
        String lower = generatedText.toLowerCase(Locale.ROOT);
        return !lower.contains("grown in ") && !lower.contains("sourced from ") && !lower.contains("harvested in ");
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a;
        return b != null ? b : "";
    }

    private static String titleCase(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String[] words = raw.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String w = words[i];
            if (w.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0)));
            if (w.length() > 1) {
                sb.append(w.substring(1));
            }
        }
        return sb.toString();
    }

    private static TransactionOperations buildReadTemplate(PlatformTransactionManager transactionManager) {
        if (transactionManager == null) {
            return TransactionOperations.withoutTransaction();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        template.setReadOnly(true);
        return template;
    }
}
