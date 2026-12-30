package com.agriconnect.backend.service;

import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.util.ProductSearchSupport;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductSearchSupportUnitTest {

    @Test
    void tokenizeDeduplicatesPreservesHyphenAndCapsAtFiveTokens() {
        List<String> tokens = ProductSearchSupport.tokenize(
                "Organic DRY-LAND red tomato fresh mango organic extra seventh");
        assertThat(tokens).containsExactly("organic", "dry-land", "red", "tomato", "fresh");
        assertThat(tokens).hasSize(ProductSearchSupport.MAX_SEARCH_TOKENS);
    }

    @Test
    void rejectsExcessivelyLongSearchInput() {
        assertThatThrownBy(() -> ProductSearchSupport.normalizeAndValidateSearch("x".repeat(121)))
                .isInstanceOf(BadRequestException.class);
        assertThat(ProductSearchSupport.normalizeAndValidateSearch("   ")).isNull();
    }

    @Test
    void matchesFarmingTypeKeywords() {
        assertThat(ProductSearchSupport.matchesFarmingTypeToken("organic", FarmingType.ORGANIC)).isTrue();
        assertThat(ProductSearchSupport.matchesFarmingTypeToken("orga", FarmingType.ORGANIC)).isTrue();
        assertThat(ProductSearchSupport.matchesFarmingTypeToken("conventional", FarmingType.CONVENTIONAL)).isTrue();
        assertThat(ProductSearchSupport.matchesFarmingTypeToken("org", FarmingType.ORGANIC)).isFalse();
    }

    @Test
    void relevanceScorePrefersExactNameOverDescriptionMatchAndHandlesBoundedTypos() {
        Product exactNameProduct = product("Alphonso Mango", "Sweet tropical harvest", "Fruits", FarmingType.ORGANIC, true);
        Product descOnlyProduct = product("Seasonal Basket", "Contains alphonso mango slices", "Combos", FarmingType.ORGANIC, false);

        List<String> tokens = ProductSearchSupport.tokenize("alphonso mango");
        int exactScore = ProductSearchSupport.scoreProduct(exactNameProduct, "alphonso mango", tokens, false).score();
        int descScore = ProductSearchSupport.scoreProduct(descOnlyProduct, "alphonso mango", tokens, false).score();
        assertThat(exactScore).isGreaterThan(descScore);

        List<String> typoTokens = ProductSearchSupport.tokenize("orgnic manog");
        ProductSearchSupport.SearchScore fuzzyMatch =
                ProductSearchSupport.scoreProduct(exactNameProduct, "orgnic manog", typoTokens, true);
        assertThat(fuzzyMatch.score()).isGreaterThan(0);
        assertThat(fuzzyMatch.fuzzyMatched()).isTrue();

        List<String> garbageTokens = ProductSearchSupport.tokenize("no-such-harvest-xyz-999");
        ProductSearchSupport.SearchScore noMatch =
                ProductSearchSupport.scoreProduct(exactNameProduct, "no-such-harvest-xyz-999", garbageTokens, true);
        assertThat(noMatch.score()).isZero();
    }

    @Test
    void extractShoppingIntentParsesBudgetFarmingLocationAndModeSafely() {
        ProductSearchSupport.ShoppingIntent budget =
                ProductSearchSupport.extractShoppingIntent("Fresh organic vegetables under 200 rupees");
        assertThat(budget.intentMode()).isEqualTo("BUDGET");
        assertThat(budget.maxPrice()).isEqualByComparingTo("200");
        assertThat(budget.farmingType()).isEqualTo(FarmingType.ORGANIC);
        assertThat(budget.tokens()).containsExactly("organic", "vegetables");

        ProductSearchSupport.ShoppingIntent nearby =
                ProductSearchSupport.extractShoppingIntent("Compare tomatoes and spinach from Nashik farms");
        assertThat(nearby.intentMode()).isEqualTo("COMPARE");
        assertThat(nearby.locationHint()).isEqualTo("nashik");
        assertThat(nearby.tokens()).contains("tomatoes", "spinach");

        ProductSearchSupport.ShoppingIntent basket =
                ProductSearchSupport.extractShoppingIntent("Suggest items for a dinner basket");
        assertThat(basket.intentMode()).isEqualTo("MEAL_BASKET");
    }

    private Product product(String name, String description, String categoryName,
                            FarmingType farmingType, boolean organicVerified) {
        Category cat = new Category();
        cat.setName(categoryName);
        cat.setSlug(categoryName.toLowerCase());

        Product p = new Product();
        p.setName(name);
        p.setDescription(description);
        p.setCategory(cat);
        p.setFarmingType(farmingType);
        p.setOrganicVerified(organicVerified);
        p.setAvailableQuantity(new BigDecimal("10.00"));
        return p;
    }
}
