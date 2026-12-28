package com.agriconnect.backend.util;

import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.exception.BadRequestException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure utility for bounded tokenization, farming-type keyword awareness,
 * deterministic relevance scoring, and bounded typo tolerance on public catalog products.
 */
public final class ProductSearchSupport {

    public static final int MAX_SEARCH_LENGTH = 120;
    public static final int MAX_SEARCH_TOKENS = 5;

    private static final Pattern QUERY_SPLIT_PATTERN = Pattern.compile("[^\\p{L}\\p{Nd}-]+");
    private static final Pattern WORD_SPLIT_PATTERN = Pattern.compile("[^\\p{L}\\p{Nd}]+");

    private ProductSearchSupport() {
    }

    public static String normalizeAndValidateSearch(String rawSearch) {
        if (rawSearch == null) {
            return null;
        }
        String trimmed = rawSearch.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_SEARCH_LENGTH) {
            throw new BadRequestException("Search query must not exceed " + MAX_SEARCH_LENGTH + " characters");
        }
        return trimmed;
    }

    public static List<String> tokenize(String normalizedSearch) {
        if (normalizedSearch == null || normalizedSearch.isBlank()) {
            return List.of();
        }
        String[] parts = QUERY_SPLIT_PATTERN.split(normalizedSearch.toLowerCase(Locale.ROOT));
        Set<String> unique = new LinkedHashSet<>();
        for (String part : parts) {
            String token = part.trim();
            if (!token.isEmpty()) {
                unique.add(token);
                if (unique.size() >= MAX_SEARCH_TOKENS) {
                    break;
                }
            }
        }
        return List.copyOf(unique);
    }

    public static String escapeLike(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    public static boolean matchesFarmingTypeToken(String token, FarmingType target) {
        if (token == null || token.isBlank() || target == null) {
            return false;
        }
        String normalized = token.toLowerCase(Locale.ROOT);
        if (target == FarmingType.ORGANIC) {
            return "organic".equals(normalized)
                    || (normalized.length() >= 4 && "organic".startsWith(normalized));
        }
        if (target == FarmingType.CONVENTIONAL) {
            return "conventional".equals(normalized)
                    || (normalized.length() >= 4 && "conventional".startsWith(normalized));
        }
        return false;
    }

    /**
     * Scores how well a visible catalog product matches the normalized query and its tokens.
     * Returns 0 if the product does not satisfy all tokens (either directly or within bounded typo rules).
     */
    public static SearchScore scoreProduct(Product product,
                                           String normalizedQuery,
                                           List<String> tokens,
                                           boolean allowFuzzy) {
        if (product == null || tokens == null || tokens.isEmpty()) {
            return new SearchScore(0, false);
        }

        String lowerQuery = normalizedQuery.toLowerCase(Locale.ROOT);
        String name = safeLower(product.getName());
        String desc = safeLower(product.getDescription());
        String catName = product.getCategory() != null ? safeLower(product.getCategory().getName()) : "";
        String catSlug = product.getCategory() != null ? safeLower(product.getCategory().getSlug()) : "";
        String location = safeLower(product.getLocation());
        List<String> searchableWords = allowFuzzy
                ? extractSearchableWords(product, name, catName, location)
                : List.of();
        List<String> nameWords = splitWords(name);
        List<String> catWords = splitWords(catName);

        int totalScore = 0;
        boolean usedFuzzy = false;

        if (name.equals(lowerQuery)) {
            totalScore += 140;
        } else if (name.startsWith(lowerQuery)) {
            totalScore += 85;
        } else if (name.contains(lowerQuery)) {
            totalScore += 55;
        }

        for (String token : tokens) {
            int tokenScore = scoreDirectToken(
                    product, token, name, desc, catName, catSlug, location, nameWords, catWords);
            if (tokenScore == 0 && allowFuzzy) {
                int fuzzyScore = scoreFuzzyToken(product, token, searchableWords);
                if (fuzzyScore > 0) {
                    tokenScore = fuzzyScore;
                    usedFuzzy = true;
                }
            }
            if (tokenScore == 0) {
                return new SearchScore(0, false);
            }
            totalScore += tokenScore;
        }

        if (product.getAvailableQuantity() != null
                && product.getAvailableQuantity().compareTo(BigDecimal.ZERO) > 0) {
            totalScore += 10;
        }
        if (product.isOrganicVerified()) {
            totalScore += 3;
        }
        return new SearchScore(totalScore, usedFuzzy);
    }

    private static int scoreDirectToken(Product product,
                                        String token,
                                        String name,
                                        String desc,
                                        String catName,
                                        String catSlug,
                                        String location,
                                        List<String> nameWords,
                                        List<String> catWords) {
        int score = 0;
        if (nameWords.contains(token)) {
            score += 36;
        } else if (name.contains(token)) {
            score += 24;
        }

        if (catWords.contains(token)) {
            score += 22;
        } else if (catName.contains(token) || catSlug.contains(token)) {
            score += 14;
        }

        if (matchesFarmingTypeToken(token, product.getFarmingType())) {
            score += 18;
        } else if (matchesFarmingTypeToken(token, FarmingType.ORGANIC) && product.isOrganicVerified()) {
            score += 14;
        }

        if (desc.contains(token)) {
            score += 8;
        }
        if (location.contains(token)) {
            score += 6;
        }
        return score;
    }

    private static int scoreFuzzyToken(Product product, String token, List<String> searchableWords) {
        if (token.length() < 4) {
            return 0;
        }
        int maxDist = token.length() >= 7 ? 2 : 1;
        int bestDist = Integer.MAX_VALUE;

        if ((product.getFarmingType() == FarmingType.ORGANIC || product.isOrganicVerified())
                && isWithinEditDistance(token, "organic", maxDist)) {
            int d = boundedDamerauLevenshtein(token, "organic", maxDist);
            if (d <= maxDist) {
                bestDist = Math.min(bestDist, d);
            }
        }
        if (product.getFarmingType() == FarmingType.CONVENTIONAL
                && isWithinEditDistance(token, "conventional", maxDist)) {
            int d = boundedDamerauLevenshtein(token, "conventional", maxDist);
            if (d <= maxDist) {
                bestDist = Math.min(bestDist, d);
            }
        }

        for (String word : searchableWords) {
            if (word.length() < 3 || !isWithinEditDistance(token, word, maxDist)) {
                continue;
            }
            int d = boundedDamerauLevenshtein(token, word, maxDist);
            if (d >= 0 && d <= maxDist && d < bestDist) {
                bestDist = d;
                if (bestDist == 1) {
                    break;
                }
            }
        }

        if (bestDist == 1) {
            return 16;
        }
        if (bestDist == 2) {
            return 9;
        }
        return 0;
    }

    private static List<String> extractSearchableWords(Product product,
                                                       String name,
                                                       String catName,
                                                       String location) {
        List<String> words = new ArrayList<>();
        words.addAll(splitWords(name));
        words.addAll(splitWords(catName));
        words.addAll(splitWords(location));
        if (product.getDescription() != null && !product.getDescription().isBlank()) {
            // Bound description tokens scanned for fuzzy fallback to first 24 words
            List<String> descWords = splitWords(safeLower(product.getDescription()));
            for (int i = 0; i < Math.min(descWords.size(), 24); i++) {
                words.add(descWords.get(i));
            }
        }
        return words;
    }

    private static List<String> splitWords(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String[] split = WORD_SPLIT_PATTERN.split(text);
        List<String> words = new ArrayList<>(split.length);
        for (String s : split) {
            if (!s.isBlank()) {
                words.add(s);
            }
        }
        return words;
    }

    private static boolean isWithinEditDistance(String a, String b, int maxDist) {
        return Math.abs(a.length() - b.length()) <= maxDist;
    }

    /**
     * Optimal String Alignment (restricted Damerau-Levenshtein) distance with early exit above maxDist.
     */
    public static int boundedDamerauLevenshtein(String source, String target, int maxDist) {
        int n = source.length();
        int m = target.length();
        if (Math.abs(n - m) > maxDist) {
            return maxDist + 1;
        }
        int[][] dp = new int[n + 1][m + 1];
        for (int i = 0; i <= n; i++) {
            dp[i][0] = i;
        }
        for (int j = 0; j <= m; j++) {
            dp[0][j] = j;
        }
        for (int i = 1; i <= n; i++) {
            int rowMin = Integer.MAX_VALUE;
            char sc = source.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                char tc = target.charAt(j - 1);
                int cost = (sc == tc) ? 0 : 1;
                int val = Math.min(
                        Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                        dp[i - 1][j - 1] + cost);
                if (i > 1 && j > 1
                        && sc == target.charAt(j - 2)
                        && source.charAt(i - 2) == tc) {
                    val = Math.min(val, dp[i - 2][j - 2] + cost);
                }
                dp[i][j] = val;
                if (val < rowMin) {
                    rowMin = val;
                }
            }
            if (rowMin > maxDist) {
                return maxDist + 1;
            }
        }
        return dp[n][m];
    }

    private static String safeLower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    public record SearchScore(int score, boolean fuzzyMatched) {
    }
}
