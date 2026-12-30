package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.util.ProductSearchSupport;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class ProductSpecifications {

    public static final Set<String> ALLOWED_SORT_FIELDS =
            Set.of("createdAt", "updatedAt", "name", "price", "availableQuantity", "relevance", "popularity");

    private ProductSpecifications() {
    }

    public static Specification<Product> filter(UUID farmerId, ApprovalStatus approvalStatus, Boolean active) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (farmerId != null) {
                predicates.add(cb.equal(root.get("farmer").get("id"), farmerId));
            }
            if (approvalStatus != null) {
                predicates.add(cb.equal(root.get("approvalStatus"), approvalStatus));
            }
            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    public static Specification<Product> publicCatalog(String search,
                                                       UUID categoryId,
                                                       String categorySlug,
                                                       BigDecimal minPrice,
                                                       BigDecimal maxPrice,
                                                       FarmingType farmingType,
                                                       Boolean inStockOnly) {
        return publicCatalog(search, categoryId, categorySlug, minPrice, maxPrice, farmingType, inStockOnly, null);
    }

    public static Specification<Product> publicCatalog(String search,
                                                       UUID categoryId,
                                                       String categorySlug,
                                                       BigDecimal minPrice,
                                                       BigDecimal maxPrice,
                                                       FarmingType farmingType,
                                                       Boolean inStockOnly,
                                                       String location) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // Only approved, active products in active categories from approved, active farmers
            predicates.add(cb.equal(root.get("approvalStatus"), ApprovalStatus.APPROVED));
            predicates.add(cb.isTrue(root.get("active")));
            predicates.add(cb.isTrue(root.get("category").get("active")));
            predicates.add(cb.equal(root.get("farmer").get("approvalStatus"), ApprovalStatus.APPROVED));
            predicates.add(cb.equal(root.get("farmer").get("user").get("status"), AccountStatus.ACTIVE));

            if (search != null && !search.isBlank()) {
                List<String> tokens = ProductSearchSupport.tokenize(search);
                for (String token : tokens) {
                    String pattern = "%" + ProductSearchSupport.escapeLike(token) + "%";
                    List<Predicate> tokenBranches = new ArrayList<>();
                    tokenBranches.add(cb.like(cb.lower(root.get("name")), pattern, '\\'));
                    tokenBranches.add(cb.like(cb.lower(cb.coalesce(root.get("description"), "")), pattern, '\\'));
                    tokenBranches.add(cb.like(cb.lower(cb.coalesce(root.get("category").get("name"), "")), pattern, '\\'));
                    tokenBranches.add(cb.like(cb.lower(cb.coalesce(root.get("category").get("slug"), "")), pattern, '\\'));
                    tokenBranches.add(cb.like(cb.lower(cb.coalesce(root.get("location"), "")), pattern, '\\'));
                    tokenBranches.add(cb.like(cb.lower(cb.coalesce(root.get("farmer").get("farmName"), "")), pattern, '\\'));
                    tokenBranches.add(cb.like(cb.lower(cb.coalesce(root.get("farmer").get("city"), "")), pattern, '\\'));
                    tokenBranches.add(cb.like(cb.lower(cb.coalesce(root.get("farmer").get("state"), "")), pattern, '\\'));

                    if (ProductSearchSupport.matchesFarmingTypeToken(token, FarmingType.ORGANIC)) {
                        tokenBranches.add(cb.equal(root.get("farmingType"), FarmingType.ORGANIC));
                        tokenBranches.add(cb.isTrue(root.get("organicVerified")));
                    }
                    if (ProductSearchSupport.matchesFarmingTypeToken(token, FarmingType.CONVENTIONAL)) {
                        tokenBranches.add(cb.equal(root.get("farmingType"), FarmingType.CONVENTIONAL));
                    }
                    predicates.add(cb.or(tokenBranches.toArray(Predicate[]::new)));
                }
            }
            if (location != null && !location.isBlank()) {
                String locPattern = "%" + ProductSearchSupport.escapeLike(location.trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(cb.coalesce(root.get("location"), "")), locPattern, '\\'),
                        cb.like(cb.lower(cb.coalesce(root.get("farmer").get("city"), "")), locPattern, '\\'),
                        cb.like(cb.lower(cb.coalesce(root.get("farmer").get("state"), "")), locPattern, '\\'),
                        cb.like(cb.lower(cb.coalesce(root.get("farmer").get("farmName"), "")), locPattern, '\\')
                ));
            }
            if (categoryId != null) {
                predicates.add(cb.equal(root.get("category").get("id"), categoryId));
            }
            if (categorySlug != null && !categorySlug.isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("category").get("slug")),
                        categorySlug.trim().toLowerCase(Locale.ROOT)));
            }
            if (minPrice != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("price"), minPrice));
            }
            if (maxPrice != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("price"), maxPrice));
            }
            if (farmingType != null) {
                predicates.add(cb.equal(root.get("farmingType"), farmingType));
            }
            if (Boolean.TRUE.equals(inStockOnly)) {
                predicates.add(cb.greaterThan(root.get("availableQuantity"), BigDecimal.ZERO));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
