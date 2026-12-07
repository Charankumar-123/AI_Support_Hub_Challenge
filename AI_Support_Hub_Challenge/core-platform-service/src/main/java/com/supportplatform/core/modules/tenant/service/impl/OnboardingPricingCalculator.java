package com.supportplatform.core.modules.tenant.service.impl;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.billing.dto.response.PricingCatalogResponseDto;
import com.supportplatform.core.modules.billing.entity.CreditTopUpPackEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionPlanEntity;
import com.supportplatform.core.modules.billing.repository.CreditRateCardRepository;
import com.supportplatform.core.modules.billing.repository.CreditTopUpPackRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;

/**
 * Single-Responsibility Pricing Catalog Loader & Authoritative Server-Side Quote Calculator.
 * Eliminates duplicated pricing math across registration, checkout, and payment order flows.
 */
@Component
@RequiredArgsConstructor
public class OnboardingPricingCalculator {

    private final SubscriptionPlanRepository planRepository;
    private final CreditTopUpPackRepository creditPackRepository;
    private final CreditRateCardRepository rateCardRepository;

    public record AuthoritativePricingQuote(
            SubscriptionPlanEntity plan,
            CreditTopUpPackEntity pack,
            String billingCycle,
            long expectedAmountPaise,
            long expectedPlanCredits,
            long expectedTopUpCredits
    ) {
        public long expectedTotalCredits() {
            return expectedPlanCredits + expectedTopUpCredits;
        }
    }

    @Transactional(readOnly = true)
    public PricingCatalogResponseDto loadPricingCatalog() {
        var plans = planRepository.findByIsActiveTrueOrderBySortOrderAsc().stream()
                .map(p -> PricingCatalogResponseDto.PlanItemDto.builder()
                        .planCode(p.getPlanCode())
                        .displayName(p.getDisplayName())
                        .tagline(p.getTagline())
                        .monthlyPricePaise(p.getMonthlyPricePaise())
                        .annualPricePaise(p.getAnnualPricePaise())
                        .monthlyPriceUsd(p.getMonthlyPriceUsd())
                        .includedMonthlyCredits(p.getIncludedMonthlyCredits())
                        .maxAgentSeats(p.getMaxAgentSeats())
                        .entitlements(Arrays.stream(p.getEntitlements().split(","))
                                .map(String::trim)
                                .filter(s -> !s.isBlank())
                                .toList())
                        .highlightBadge(p.getHighlightBadge())
                        .build())
                .toList();

        var packs = creditPackRepository.findByIsActiveTrueOrderBySortOrderAsc().stream()
                .map(c -> PricingCatalogResponseDto.CreditPackItemDto.builder()
                        .packCode(c.getPackCode())
                        .displayName(c.getDisplayName())
                        .credits(c.getCredits())
                        .pricePaise(c.getPricePaise())
                        .priceUsd(c.getPriceUsd())
                        .bonusPercentage(c.getBonusPercentage())
                        .build())
                .toList();

        var rateCards = rateCardRepository.findByIsActiveTrue().stream()
                .map(r -> PricingCatalogResponseDto.RateCardItemDto.builder()
                        .usageCategory(r.getUsageCategory())
                        .displayName(r.getDisplayName())
                        .creditsPerUnit(r.getCreditsPerUnit())
                        .unitLabel(r.getUnitLabel())
                        .chargePolicy(r.getChargePolicy())
                        .build())
                .toList();

        return PricingCatalogResponseDto.builder()
                .plans(plans)
                .creditTopUpPacks(packs)
                .rateCards(rateCards)
                .build();
    }

    @Transactional(readOnly = true)
    public AuthoritativePricingQuote calculateQuote(
            String rawPlanCode,
            String rawBillingCycle,
            String rawPackCode,
            boolean requireActiveOnly) {
        String planCode = (rawPlanCode != null && !rawPlanCode.isBlank()) ? rawPlanCode.trim().toUpperCase() : "GROWTH";
        String billingCycle = "ANNUAL".equalsIgnoreCase(rawBillingCycle) ? "ANNUAL" : "MONTHLY";
        String packCode = (rawPackCode != null && !rawPackCode.isBlank()) ? rawPackCode.trim().toUpperCase() : "NONE";

        SubscriptionPlanEntity plan = planRepository.findById(planCode)
                .filter(p -> !requireActiveOnly || Boolean.TRUE.equals(p.getIsActive()))
                .orElseThrow(() -> new ApiException(
                        (requireActiveOnly ? "Invalid or inactive subscription plan: " : "Unknown subscription plan: ") + planCode,
                        HttpStatus.BAD_REQUEST));

        CreditTopUpPackEntity pack = creditPackRepository.findById(packCode)
                .filter(c -> !requireActiveOnly || Boolean.TRUE.equals(c.getIsActive()))
                .orElseThrow(() -> new ApiException(
                        (requireActiveOnly ? "Invalid or inactive credit pack: " : "Unknown credit pack: ") + packCode,
                        HttpStatus.BAD_REQUEST));

        long basePricePaise = "ANNUAL".equals(billingCycle) ? plan.getAnnualPricePaise() : plan.getMonthlyPricePaise();
        long expectedAmountPaise = basePricePaise + pack.getPricePaise();
        long expectedPlanCredits = "ANNUAL".equals(billingCycle)
                ? plan.getIncludedMonthlyCredits() * 12L
                : plan.getIncludedMonthlyCredits();
        long expectedTopUpCredits = pack.getCredits();

        return new AuthoritativePricingQuote(
                plan, pack, billingCycle, expectedAmountPaise, expectedPlanCredits, expectedTopUpCredits);
    }
}
