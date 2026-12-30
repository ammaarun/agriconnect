package com.agriconnect.backend.util;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Shared sanitization and guardrail helpers for AI prompt construction and output filtering.
 */
public final class PromptSafetySupport {

    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\p{Cntrl}&&[^\\n\\t]]");
    private static final Pattern INJECTION_PATTERN = Pattern.compile(
            "(?is)\\b("
                    + "ignore\\s+(?:all\\s+)?(?:previous|prior|above)\\s+instructions?"
                    + "|disregard\\s+(?:your\\s+)?(?:rules|instructions|system)"
                    + "|reveal\\s+(?:the\\s+)?(?:system\\s+prompt|api\\s*key|secret|password|jwt|token)"
                    + "|other\\s+farmers?(?:'s|s)?\\s+(?:data|revenue|orders|products|earnings)"
                    + "|all\\s+users?(?:'s|s)?\\s+(?:data|emails|phones|addresses)"
                    + "|bypass\\s+(?:security|auth|isolation|ownership)"
                    + ")\\b");

    private static final List<String> UNVERIFIED_CLAIM_TERMS = List.of(
            "usda organic",
            "india organic certified",
            "npop certified",
            "fssai certified",
            "iso certified",
            "lab tested",
            "100% pesticide free",
            "chemical free certified",
            "cures ",
            "clinically proven",
            "high protein",
            "vitamin ",
            "calories per"
    );

    private PromptSafetySupport() {
    }

    public static String cleanUserInput(String raw, int maxLength) {
        if (raw == null) {
            return "";
        }
        String stripped = CONTROL_CHARS.matcher(raw).replaceAll(" ").replaceAll("\\s+", " ").trim();
        if (stripped.length() > maxLength) {
            return stripped.substring(0, maxLength).trim();
        }
        return stripped;
    }

    public static boolean containsPromptInjection(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return INJECTION_PATTERN.matcher(text).find();
    }

    public static boolean containsUnverifiedClaim(String text, boolean organicVerified) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (!organicVerified && (lower.contains("certified organic") || lower.contains("organic certified"))) {
            return true;
        }
        for (String term : UNVERIFIED_CLAIM_TERMS) {
            if (lower.contains(term)) {
                return true;
            }
        }
        return false;
    }
}
