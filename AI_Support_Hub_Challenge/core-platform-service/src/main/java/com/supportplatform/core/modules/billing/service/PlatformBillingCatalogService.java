package com.supportplatform.core.modules.billing.service;

import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.billing.dto.request.UpsertCreditPackRequestDto;
import com.supportplatform.core.modules.billing.dto.request.UpsertCreditRateCardRequestDto;
import com.supportplatform.core.modules.billing.dto.request.UpsertSubscriptionPlanRequestDto;
import com.supportplatform.core.modules.billing.dto.response.AdminBillingCatalogDtos.AdminCreditPackDto;
import com.supportplatform.core.modules.billing.dto.response.AdminBillingCatalogDtos.AdminPlanDto;
import com.supportplatform.core.modules.billing.dto.response.AdminBillingCatalogDtos.AdminRateCardDto;
import com.supportplatform.core.modules.billing.dto.response.AdminBillingCatalogDtos.PaymentTransactionSummaryDto;
import com.supportplatform.core.modules.billing.entity.CreditRateCardEntity;
import com.supportplatform.core.modules.billing.entity.CreditTopUpPackEntity;
import com.supportplatform.core.modules.billing.entity.PaymentTransactionEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionPlanEntity;
import com.supportplatform.core.modules.billing.repository.CreditRateCardRepository;
import com.supportplatform.core.modules.billing.repository.CreditTopUpPackRepository;
import com.supportplatform.core.modules.billing.repository.PaymentTransactionRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionPlanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class PlatformBillingCatalogService {

    private final SubscriptionPlanRepository planRepository;
    private final CreditTopUpPackRepository creditPackRepository;
    private final CreditRateCardRepository rateCardRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;

    @Transactional(readOnly = true)
    public List<AdminPlanDto> listAllPlans() {
        return planRepository.findAllByOrderBySortOrderAsc().stream()
                .map(this::toPlanDto)
                .toList();
    }

    @Transactional
    public AdminPlanDto upsertPlan(UpsertSubscriptionPlanRequestDto req) {
        String code = req.getPlanCode().trim().toUpperCase();
        SubscriptionPlanEntity entity = planRepository.findById(code)
                .orElseGet(() -> SubscriptionPlanEntity.builder().planCode(code).build());

        entity.setDisplayName(req.getDisplayName().trim());
        entity.setTagline(req.getTagline().trim());
        entity.setMonthlyPricePaise(req.getMonthlyPricePaise());
        entity.setAnnualPricePaise(req.getAnnualPricePaise());
        entity.setMonthlyPriceUsd(req.getMonthlyPriceUsd());
        entity.setIncludedMonthlyCredits(req.getIncludedMonthlyCredits());
        entity.setMaxAgentSeats(req.getMaxAgentSeats());
        entity.setEntitlements(req.getEntitlements() != null && !req.getEntitlements().isEmpty()
                ? String.join(",", req.getEntitlements().stream().map(String::trim).filter(s -> !s.isBlank()).toList())
                : "AI_COPILOT");
        entity.setHighlightBadge(req.getHighlightBadge() != null && !req.getHighlightBadge().isBlank() ? req.getHighlightBadge().trim() : null);
        entity.setSortOrder(req.getSortOrder());
        entity.setIsActive(req.getIsActive() != null ? req.getIsActive() : true);
        entity.setUpdatedAt(Instant.now());

        SubscriptionPlanEntity saved = planRepository.save(entity);
        log.info("Upserted subscription plan: code={}, active={}", saved.getPlanCode(), saved.getIsActive());
        return toPlanDto(saved);
    }

    @Transactional(readOnly = true)
    public List<AdminCreditPackDto> listAllCreditPacks() {
        return creditPackRepository.findAllByOrderBySortOrderAsc().stream()
                .map(this::toPackDto)
                .toList();
    }

    @Transactional
    public AdminCreditPackDto upsertCreditPack(UpsertCreditPackRequestDto req) {
        String code = req.getPackCode().trim().toUpperCase();
        CreditTopUpPackEntity entity = creditPackRepository.findById(code)
                .orElseGet(() -> CreditTopUpPackEntity.builder().packCode(code).build());

        entity.setDisplayName(req.getDisplayName().trim());
        entity.setCredits(req.getCredits());
        entity.setPricePaise(req.getPricePaise());
        entity.setPriceUsd(req.getPriceUsd());
        entity.setBonusPercentage(req.getBonusPercentage());
        entity.setSortOrder(req.getSortOrder());
        entity.setIsActive(req.getIsActive() != null ? req.getIsActive() : true);
        entity.setUpdatedAt(Instant.now());

        CreditTopUpPackEntity saved = creditPackRepository.save(entity);
        log.info("Upserted credit pack: code={}, credits={}, active={}", saved.getPackCode(), saved.getCredits(), saved.getIsActive());
        return toPackDto(saved);
    }

    @Transactional(readOnly = true)
    public List<AdminRateCardDto> listAllRateCards() {
        return rateCardRepository.findAll().stream()
                .map(this::toRateCardDto)
                .toList();
    }

    @Transactional
    public AdminRateCardDto updateRateCard(String usageCategory, UpsertCreditRateCardRequestDto req) {
        String normalizedCategory = usageCategory.trim().toUpperCase();
        CreditRateCardEntity entity = rateCardRepository.findById(normalizedCategory)
                .orElseThrow(() -> new ApiException("Unknown credit rate card category: " + normalizedCategory, HttpStatus.NOT_FOUND));

        entity.setDisplayName(req.getDisplayName().trim());
        entity.setCreditsPerUnit(req.getCreditsPerUnit());
        entity.setUnitLabel(req.getUnitLabel().trim());
        entity.setChargePolicy(req.getChargePolicy().trim());
        if (req.getIsActive() != null) {
            entity.setIsActive(req.getIsActive());
        }
        entity.setUpdatedAt(Instant.now());

        CreditRateCardEntity saved = rateCardRepository.save(entity);
        log.info("Updated credit rate card: category={}, creditsPerUnit={}", saved.getUsageCategory(), saved.getCreditsPerUnit());
        return toRateCardDto(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<PaymentTransactionSummaryDto> listTransactions(int page, int size) {
        int boundedSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<PaymentTransactionEntity> txPage = paymentTransactionRepository.findAll(pageable);

        List<PaymentTransactionSummaryDto> items = txPage.getContent().stream()
                .map(tx -> PaymentTransactionSummaryDto.builder()
                        .id(tx.getId())
                        .registrationId(tx.getRegistrationId())
                        .organizationId(tx.getOrganizationId())
                        .razorpayOrderId(tx.getRazorpayOrderId())
                        .razorpayPaymentId(tx.getRazorpayPaymentId())
                        .expectedAmountPaise(tx.getExpectedAmountPaise())
                        .capturedAmountPaise(tx.getCapturedAmountPaise())
                        .currency(tx.getCurrency())
                        .status(tx.getStatus())
                        .verifiedVia(tx.getVerifiedVia())
                        .createdAtUtc(tx.getCreatedAt() != null ? tx.getCreatedAt().toString() : null)
                        .build())
                .toList();

        return PagedResponse.of(txPage, items);
    }

    private AdminPlanDto toPlanDto(SubscriptionPlanEntity p) {
        return AdminPlanDto.builder()
                .planCode(p.getPlanCode())
                .displayName(p.getDisplayName())
                .tagline(p.getTagline())
                .monthlyPricePaise(p.getMonthlyPricePaise())
                .annualPricePaise(p.getAnnualPricePaise())
                .monthlyPriceUsd(p.getMonthlyPriceUsd())
                .includedMonthlyCredits(p.getIncludedMonthlyCredits())
                .maxAgentSeats(p.getMaxAgentSeats())
                .entitlements(p.getEntitlements() != null
                        ? Arrays.stream(p.getEntitlements().split(",")).map(String::trim).filter(s -> !s.isBlank()).toList()
                        : List.of())
                .highlightBadge(p.getHighlightBadge())
                .sortOrder(p.getSortOrder())
                .isActive(p.getIsActive())
                .updatedAtUtc(p.getUpdatedAt() != null ? p.getUpdatedAt().toString() : null)
                .build();
    }

    private AdminCreditPackDto toPackDto(CreditTopUpPackEntity c) {
        return AdminCreditPackDto.builder()
                .packCode(c.getPackCode())
                .displayName(c.getDisplayName())
                .credits(c.getCredits())
                .pricePaise(c.getPricePaise())
                .priceUsd(c.getPriceUsd())
                .bonusPercentage(c.getBonusPercentage())
                .sortOrder(c.getSortOrder())
                .isActive(c.getIsActive())
                .updatedAtUtc(c.getUpdatedAt() != null ? c.getUpdatedAt().toString() : null)
                .build();
    }

    private AdminRateCardDto toRateCardDto(CreditRateCardEntity r) {
        return AdminRateCardDto.builder()
                .usageCategory(r.getUsageCategory())
                .displayName(r.getDisplayName())
                .creditsPerUnit(r.getCreditsPerUnit())
                .unitLabel(r.getUnitLabel())
                .chargePolicy(r.getChargePolicy())
                .isActive(r.getIsActive())
                .updatedAtUtc(r.getUpdatedAt() != null ? r.getUpdatedAt().toString() : null)
                .build();
    }
}
