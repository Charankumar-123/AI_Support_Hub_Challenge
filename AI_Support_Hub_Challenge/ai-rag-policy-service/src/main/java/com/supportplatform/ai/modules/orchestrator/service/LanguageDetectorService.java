package com.supportplatform.ai.modules.orchestrator.service;

import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Zero-latency, domain-agnostic language detector supporting Indian scripts (Unicode ranges)
 * and explicit mid-call language switch requests.
 */
@Service
public class LanguageDetectorService {

    private static final Map<String, String> LANGUAGE_DISPLAY_NAMES = Map.ofEntries(
            Map.entry("en", "English"),
            Map.entry("hi", "Hindi (हिन्दी)"),
            Map.entry("ta", "Tamil (தமிழ்)"),
            Map.entry("te", "Telugu (తెలుగు)"),
            Map.entry("kn", "Kannada (ಕನ್ನಡ)"),
            Map.entry("ml", "Malayalam (മലയാളം)"),
            Map.entry("mr", "Marathi (मराठी)"),
            Map.entry("bn", "Bengali (বাংলা)"),
            Map.entry("gu", "Gujarati (ગુજરાતી)"),
            Map.entry("pa", "Punjabi (ਪੰਜਾਬੀ)"),
            Map.entry("or", "Odia (ଓଡ଼ିଆ)")
    );

    public String resolveEffectiveLanguage(String requestedLanguage, String customerMessage, String agentDefaultLanguage) {
        String explicitSwitch = detectExplicitLanguageSwitch(customerMessage);
        if (explicitSwitch != null) {
            return explicitSwitch;
        }
        // When the caller explicitly locked a non-English language (e.g. te-IN), never let stray STT
        // script leaks (e.g. Devanagari/Kannada phonetic characters) flip the conversation language.
        if (requestedLanguage != null && !requestedLanguage.isBlank()
                && !"auto".equalsIgnoreCase(requestedLanguage.trim())
                && isNonEnglish(requestedLanguage)) {
            return normalizeCode(requestedLanguage);
        }
        String scriptDetected = detectUnicodeScript(customerMessage);
        if (scriptDetected != null) {
            return scriptDetected;
        }
        if (requestedLanguage != null && !requestedLanguage.isBlank() && !"auto".equalsIgnoreCase(requestedLanguage.trim())) {
            return normalizeCode(requestedLanguage);
        }
        if (agentDefaultLanguage != null && !agentDefaultLanguage.isBlank()) {
            return normalizeCode(agentDefaultLanguage);
        }
        return "en";
    }

    public boolean isNonEnglish(String languageCode) {
        if (languageCode == null || languageCode.isBlank()) return false;
        String base = toBaseIso2(languageCode);
        return !"en".equals(base) && !"auto".equals(base);
    }

    public String displayNameFor(String languageCode) {
        String base = toBaseIso2(languageCode);
        return LANGUAGE_DISPLAY_NAMES.getOrDefault(base, languageCode != null ? languageCode : "English");
    }

    protected String detectExplicitLanguageSwitch(String text) {
        if (text == null || text.isBlank()) return null;
        String lower = text.toLowerCase();
        boolean switchCue = lower.contains("speak ") || lower.contains("talk ") || lower.contains("switch ")
                || lower.contains("reply ") || lower.contains("respond ") || lower.contains("in ");
        if (!switchCue) return null;

        if (lower.contains("hindi")) return "hi-IN";
        if (lower.contains("tamil")) return "ta-IN";
        if (lower.contains("telugu")) return "te-IN";
        if (lower.contains("kannada")) return "kn-IN";
        if (lower.contains("malayalam")) return "ml-IN";
        if (lower.contains("marathi")) return "mr-IN";
        if (lower.contains("bengali") || lower.contains("bangla")) return "bn-IN";
        if (lower.contains("gujarati")) return "gu-IN";
        if (lower.contains("punjabi")) return "pa-IN";
        if (lower.contains("english") && (lower.contains("switch to english") || lower.contains("speak english") || lower.contains("in english"))) {
            return "en";
        }
        return null;
    }

    protected String detectUnicodeScript(String text) {
        if (text == null || text.isBlank()) return null;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= 0x0900 && ch <= 0x097F) return "hi-IN"; // Devanagari (Hindi/Marathi)
            if (ch >= 0x0B80 && ch <= 0x0BFF) return "ta-IN"; // Tamil
            if (ch >= 0x0C00 && ch <= 0x0C7F) return "te-IN"; // Telugu
            if (ch >= 0x0C80 && ch <= 0x0CFF) return "kn-IN"; // Kannada
            if (ch >= 0x0D00 && ch <= 0x0D7F) return "ml-IN"; // Malayalam
            if (ch >= 0x0980 && ch <= 0x09FF) return "bn-IN"; // Bengali
            if (ch >= 0x0A80 && ch <= 0x0AFF) return "gu-IN"; // Gujarati
            if (ch >= 0x0A00 && ch <= 0x0A7F) return "pa-IN"; // Gurmukhi (Punjabi)
            if (ch >= 0x0B00 && ch <= 0x0B7F) return "or-IN"; // Odia
        }
        return null;
    }

    private String normalizeCode(String raw) {
        String c = raw.trim().toLowerCase();
        if (c.startsWith("english")) return "en";
        if (c.startsWith("hindi")) return "hi-IN";
        if (c.startsWith("tamil")) return "ta-IN";
        if (c.startsWith("telugu")) return "te-IN";
        if (c.startsWith("kannada")) return "kn-IN";
        if (c.startsWith("malayalam")) return "ml-IN";
        return raw.trim();
    }

    private String toBaseIso2(String code) {
        if (code == null || code.isBlank()) return "en";
        String lower = code.trim().toLowerCase();
        return lower.contains("-") ? lower.substring(0, lower.indexOf('-')) : lower;
    }
}
