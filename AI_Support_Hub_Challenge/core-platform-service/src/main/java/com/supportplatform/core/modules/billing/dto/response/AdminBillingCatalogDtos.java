package com.supportplatform.core.modules.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public class AdminBillingCatalogDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdminPlanDto {
        private String planCode;
        private String displayName;
        private String tagline;
        private Long monthlyPricePaise;
        private Long annualPricePaise;
        private Integer monthlyPriceUsd;
        private Long includedMonthlyCredits;
        private Integer maxAgentSeats;
        private List<String> entitlements;
        private String highlightBadge;
        private Integer sortOrder;
        private Boolean isActive;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdminCreditPackDto {
        private String packCode;
        private String displayName;
        private Long credits;
        private Long pricePaise;
        private Integer priceUsd;
        private Integer bonusPercentage;
        private Integer sortOrder;
        private Boolean isActive;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdminRateCardDto {
        private String usageCategory;
        private String displayName;
        private BigDecimal creditsPerUnit;
        private String unitLabel;
        private String chargePolicy;
        private Boolean isActive;
        private String updatedAtUtc;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PaymentTransactionSummaryDto {
        private UUID id;
        private UUID registrationId;
        private UUID organizationId;
        private String razorpayOrderId;
        private String razorpayPaymentId;
        private Long expectedAmountPaise;
        private Long capturedAmountPaise;
        private String currency;
        private String status;
        private String verifiedVia;
        private String createdAtUtc;
    }
}
