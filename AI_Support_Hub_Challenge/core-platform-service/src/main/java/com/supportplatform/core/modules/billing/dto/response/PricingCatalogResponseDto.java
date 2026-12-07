package com.supportplatform.core.modules.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PricingCatalogResponseDto {
    private List<PlanItemDto> plans;
    private List<CreditPackItemDto> creditTopUpPacks;
    private List<RateCardItemDto> rateCards;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlanItemDto {
        private String planCode;
        private String displayName;
        private String tagline;
        private long monthlyPricePaise;
        private long annualPricePaise;
        private int monthlyPriceUsd;
        private long includedMonthlyCredits;
        private int maxAgentSeats;
        private List<String> entitlements;
        private String highlightBadge;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreditPackItemDto {
        private String packCode;
        private String displayName;
        private long credits;
        private long pricePaise;
        private int priceUsd;
        private int bonusPercentage;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RateCardItemDto {
        private String usageCategory;
        private String displayName;
        private BigDecimal creditsPerUnit;
        private String unitLabel;
        private String chargePolicy;
    }
}
