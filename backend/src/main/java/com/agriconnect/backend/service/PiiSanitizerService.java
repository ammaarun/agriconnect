package com.agriconnect.backend.service;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Strips personal and sensitive identifiers before any text is written to or searched in Meko.
 */
@Service
public class PiiSanitizerService {

    public record SanitizationResult(String sanitizedText, int redactionCount, boolean clean) {
    }

    private record Rule(Pattern pattern, String replacement, boolean expandGroups) {
        private Rule(Pattern pattern, String replacement) {
            this(pattern, replacement, false);
        }
    }

    private static final List<Rule> RULES = List.of(
            new Rule(Pattern.compile("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}"), "[REDACTED_TOKEN]"),
            new Rule(Pattern.compile("mko_tkn_[A-Za-z0-9_-]+|rzp_(?:test|live)_[A-Za-z0-9]+|(?i)\\bBearer\\s+[A-Za-z0-9._-]+|(?i)\\b(?:password|passwd|api[-_]?key|secret|token)\\s*[:=]\\s*\\S+"), "[REDACTED_SECRET]"),
            new Rule(Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"), "[REDACTED_EMAIL]"),
            new Rule(Pattern.compile("(?<!\\d)(?:\\d{4}[\\s-]?){3}\\d{1,4}(?!\\d)"), "[REDACTED_PAYMENT]"),
            new Rule(Pattern.compile("(?<!\\d)(?:\\+?\\d{1,3}[\\s-]?)?(?:\\(?\\d{3,5}\\)?[\\s-]?)?\\d{7,10}(?!\\d)"), "[REDACTED_PHONE]"),
            new Rule(Pattern.compile("\\b[1-9]\\d{5}\\b"), "[REDACTED_PIN]"),
            new Rule(Pattern.compile("\\b(?:ORD|pay|order|rfnd)_[A-Za-z0-9-]{4,}|\\bORD-[A-Za-z0-9-]{4,}\\b"), "[REDACTED_REF]"),
            new Rule(Pattern.compile("(?i)\\b(address|street|road|lane|flat|apartment|apt|door\\s*no|house\\s*no|building)\\b[:\\s#-]*[^\\n,;]{1,60}"), "[REDACTED_ADDRESS]"),
            new Rule(Pattern.compile("(?i)\\b(my name is|i am|call me)\\s+[A-Z][a-z]+(?:\\s+[A-Z][a-z]+){0,2}"), "$1 [REDACTED_NAME]", true)
    );

    public String sanitize(String rawText) {
        return sanitizeWithReport(rawText).sanitizedText();
    }

    public boolean containsPii(String rawText) {
        return sanitizeWithReport(rawText).redactionCount() > 0;
    }

    public SanitizationResult sanitizeWithReport(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return new SanitizationResult("", 0, true);
        }
        String current = rawText.trim();
        int totalRedactions = 0;

        for (Rule rule : RULES) {
            Matcher matcher = rule.pattern().matcher(current);
            StringBuilder sb = new StringBuilder();
            int count = 0;
            while (matcher.find()) {
                count++;
                String replacement = rule.expandGroups()
                        ? rule.replacement()
                        : Matcher.quoteReplacement(rule.replacement());
                matcher.appendReplacement(sb, replacement);
            }
            if (count > 0) {
                matcher.appendTail(sb);
                current = sb.toString();
                totalRedactions += count;
            }
        }
        return new SanitizationResult(current, totalRedactions, totalRedactions == 0);
    }
}
