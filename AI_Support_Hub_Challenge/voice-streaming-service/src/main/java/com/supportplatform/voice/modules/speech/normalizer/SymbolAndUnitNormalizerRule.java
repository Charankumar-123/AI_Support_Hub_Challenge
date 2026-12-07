package com.supportplatform.voice.modules.speech.normalizer;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Normalizes common currency symbols, ampersands, and whitespace into natural
 * spoken forms.
 */
@Component
@Order(30)
public class SymbolAndUnitNormalizerRule implements SpokenTextRule {

    private static final Pattern INR_SYMBOL = Pattern.compile("₹\\s*([0-9]+(?:,[0-9]{2,3})*(?:\\.[0-9]+)?)");
    private static final Pattern USD_SYMBOL = Pattern.compile("\\$\\s*([0-9]+(?:,[0-9]{2,3})*(?:\\.[0-9]+)?)");
    private static final Pattern EUR_SYMBOL = Pattern.compile("€\\s*([0-9]+(?:,[0-9]{2,3})*(?:\\.[0-9]+)?)");
    private static final Pattern GBP_SYMBOL = Pattern.compile("£\\s*([0-9]+(?:,[0-9]{2,3})*(?:\\.[0-9]+)?)");
    private static final Pattern AMPERSAND = Pattern.compile("\\s*&\\s*");
    private static final Pattern TWENTY_FOUR_SEVEN = Pattern.compile("\\b24/7\\b");
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s{2,}");

    @Override
    public String apply(String text) {
        return apply(text, "en");
    }

    @Override
    public String apply(String text, String languageCode) {
        if (text == null || text.isBlank()) {
            return "";
        }
        boolean isEnglish = languageCode == null || languageCode.isBlank()
                || languageCode.toLowerCase().startsWith("en")
                || "auto".equalsIgnoreCase(languageCode);
        String result = text;
        if (isEnglish) {
            result = INR_SYMBOL.matcher(result).replaceAll("$1 rupees");
            result = USD_SYMBOL.matcher(result).replaceAll("$1 dollars");
            result = EUR_SYMBOL.matcher(result).replaceAll("$1 euros");
            result = GBP_SYMBOL.matcher(result).replaceAll("$1 pounds");
            result = AMPERSAND.matcher(result).replaceAll(" and ");
            result = TWENTY_FOUR_SEVEN.matcher(result).replaceAll("24 hours a day, 7 days a week");
        }
        result = result.replace("*", "");
        return MULTI_SPACE.matcher(result).replaceAll(" ").trim();
    }
}
