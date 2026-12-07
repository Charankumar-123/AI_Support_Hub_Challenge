package com.supportplatform.core.modules.billing.service;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.billing.dto.request.MeterVoiceCallRequestDto;
import com.supportplatform.core.modules.billing.dto.response.MeterVoiceCallResponseDto;
import com.supportplatform.core.modules.billing.entity.CreditLedgerEntryEntity;
import com.supportplatform.core.modules.billing.entity.CreditWalletEntity;
import com.supportplatform.core.modules.billing.repository.CreditLedgerEntryRepository;
import com.supportplatform.core.modules.billing.repository.CreditWalletRepository;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/**
 * Exact Pro-Rata Voice Credit Metering Service.
 * Pricing Policy:
 *   - Voice Support (Phone & Web Voice): 1.00 Credit = 1 Connected Minute, exact pro-rata to the second.
 *     Example: 90s -> 1.50 credits, 45s -> 0.75 credits, 15s -> 0.25 credits.
 *   - Text Chat, WhatsApp, Email, and Business Tool / Action Executions: 0.00 Credits (free in base plan).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VoiceCreditMeteringService {

    private static final BigDecimal SECONDS_PER_MINUTE = BigDecimal.valueOf(60);
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final CreditWalletRepository walletRepository;
    private final CreditLedgerEntryRepository ledgerRepository;
    private final OrganizationRepository organizationRepository;

    public BigDecimal calculateProRataCredits(long connectedSeconds) {
        if (connectedSeconds <= 0) {
            return ZERO;
        }
        return BigDecimal.valueOf(connectedSeconds)
                .divide(SECONDS_PER_MINUTE, 2, RoundingMode.HALF_UP);
    }

    @Transactional
    public MeterVoiceCallResponseDto meterVoiceCall(MeterVoiceCallRequestDto request) {
        UUID orgId = resolveOrganizationId(request);
        BigDecimal creditsToCharge = calculateProRataCredits(request.getConnectedSeconds());

        CreditWalletEntity wallet = walletRepository.findByOrganizationIdForUpdate(orgId)
                .orElseThrow(() -> new ApiException("Credit wallet not found for organization.", HttpStatus.NOT_FOUND));

        if (ledgerRepository.existsByIdempotencyKey(request.getIdempotencyKey())) {
            return MeterVoiceCallResponseDto.builder()
                    .organizationId(orgId)
                    .callSessionId(request.getCallSessionId())
                    .connectedSeconds(request.getConnectedSeconds())
                    .creditsCharged(creditsToCharge)
                    .balanceAfter(wallet.getAvailableCredits())
                    .idempotentReplay(true)
                    .usageCategory("VOICE_MINUTE")
                    .build();
        }

        if (creditsToCharge.compareTo(ZERO) == 0) {
            return MeterVoiceCallResponseDto.builder()
                    .organizationId(orgId)
                    .callSessionId(request.getCallSessionId())
                    .connectedSeconds(request.getConnectedSeconds())
                    .creditsCharged(ZERO)
                    .balanceAfter(wallet.getAvailableCredits())
                    .idempotentReplay(false)
                    .usageCategory("VOICE_MINUTE")
                    .build();
        }

        BigDecimal newBalance = wallet.getAvailableCredits().subtract(creditsToCharge).setScale(2, RoundingMode.HALF_UP);
        BigDecimal newConsumed = wallet.getLifetimeConsumedCredits().add(creditsToCharge).setScale(2, RoundingMode.HALF_UP);
        wallet.setAvailableCredits(newBalance);
        wallet.setLifetimeConsumedCredits(newConsumed);
        walletRepository.save(wallet);

        String channelLabel = request.getChannel() != null && !request.getChannel().isBlank()
                ? request.getChannel().toUpperCase()
                : "VOICE";

        ledgerRepository.save(CreditLedgerEntryEntity.builder()
                .id(UUID.randomUUID())
                .walletId(wallet.getId())
                .organizationId(orgId)
                .entryType("USAGE_DEBIT")
                .creditDelta(creditsToCharge.negate())
                .balanceAfter(newBalance)
                .usageCategory("VOICE_MINUTE")
                .description(String.format("%s call %s (%ds pro-rata @ 1.00 credit/min)",
                        channelLabel, request.getCallSessionId(), request.getConnectedSeconds()))
                .idempotencyKey(request.getIdempotencyKey())
                .traceId(MDC.get("traceId"))
                .build());

        log.info("Metered voice call: orgId={}, callSessionId={}, seconds={}, credits={}, balanceAfter={}",
                orgId, request.getCallSessionId(), request.getConnectedSeconds(), creditsToCharge, newBalance);

        return MeterVoiceCallResponseDto.builder()
                .organizationId(orgId)
                .callSessionId(request.getCallSessionId())
                .connectedSeconds(request.getConnectedSeconds())
                .creditsCharged(creditsToCharge)
                .balanceAfter(newBalance)
                .idempotentReplay(false)
                .usageCategory("VOICE_MINUTE")
                .build();
    }

    private UUID resolveOrganizationId(MeterVoiceCallRequestDto request) {
        if (request.getOrganizationId() != null) {
            return request.getOrganizationId();
        }
        if (request.getTenantKey() != null && !request.getTenantKey().isBlank()) {
            OrganizationEntity org = organizationRepository.findByTenantKey(request.getTenantKey().trim().toLowerCase())
                    .orElseThrow(() -> new ApiException("Organization not found for tenantKey.", HttpStatus.NOT_FOUND));
            return org.getId();
        }
        throw new ApiException("Either organizationId or tenantKey is required for voice metering.", HttpStatus.BAD_REQUEST);
    }
}
