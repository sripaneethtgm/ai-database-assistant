package com.sripaneeth.aidatabaseassistant.dto;

public enum QueryDecision {
    CLEAR_QUERY,
    AMBIGUOUS_QUERY,
    UNSUPPORTED_QUERY,
    INVALID;

    public static QueryDecision parse(String rawDecision) {
        if (rawDecision == null || rawDecision.isBlank()) {
            return INVALID;
        }
        String cleaned = rawDecision.trim();
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.replaceFirst("^```[a-zA-Z]*\\R?", "");
        }
        if (cleaned.endsWith("```")) {
            cleaned = cleaned.substring(0, cleaned.length() - 3).trim();
        }
        cleaned = cleaned.trim().toUpperCase();

        // Check for multiple conflicting decision tokens
        int matchCount = 0;
        if (cleaned.contains("CLEAR_QUERY")) matchCount++;
        if (cleaned.contains("AMBIGUOUS_QUERY")) matchCount++;
        if (cleaned.contains("UNSUPPORTED_QUERY")) matchCount++;

        if (matchCount > 1) {
            return INVALID;
        }

        if ("CLEAR_QUERY".equals(cleaned)) {
            return CLEAR_QUERY;
        }
        if ("AMBIGUOUS_QUERY".equals(cleaned)) {
            return AMBIGUOUS_QUERY;
        }
        if ("UNSUPPORTED_QUERY".equals(cleaned)) {
            return UNSUPPORTED_QUERY;
        }

        return INVALID;
    }
}