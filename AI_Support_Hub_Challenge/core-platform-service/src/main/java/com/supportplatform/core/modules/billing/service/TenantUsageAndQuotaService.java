package com.supportplatform.core.modules.billing.service;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.entity.TenantMonthlyUsageEntity;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.billing.repository.TenantMonthlyUsageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Tracks and enforces per-organization SaaS monthly subscription entitlements:
 * conversations, AI turns/tokens, voice seconds, WhatsApp messages, emails, and attachment storage.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class TenantUsageAndQuotaService {

    private final TenantMonthlyUsageRepository usageRepository;
    private final SubscriptionRepository subscriptionRepository;

    public static String currentMonthKey() {
        return YearMonth.now(ZoneOffset.UTC).toString();
    }

    @Transactional
    public TenantMonthlyUsageEntity getOrCreateCurrentMonthUsage(UUID organizationId) {
        String month = currentMonthKey();
        return usageRepository.findByOrganizationIdAndUsageMonth(organizationId, month)
                .orElseGet(() -> usageRepository.save(TenantMonthlyUsageEntity.builder()
                        .id(UUID.randomUUID())
                        .organizationId(organizationId)
                        .usageMonth(month)
                        .build()));
    }

    @Transactional
    public void recordConversationStarted(UUID organizationId) {
        if (organizationId == null) return;
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(organizationId).orElse(null);
        TenantMonthlyUsageEntity usage = lockOrCreateUsage(organizationId);
        long limit = sub != null && sub.getMonthlyConversationLimit() != null
                ? sub.getMonthlyConversationLimit() : 0L;
        if (limit > 0 && usage.getConversationsCount() >= limit) {
            throw new ApiException(
                    "Monthly conversation limit reached (" + usage.getConversationsCount() + "/" + limit + "). Upgrade subscription to continue.",
                    HttpStatus.PAYMENT_REQUIRED);
        }
        usage.setConversationsCount(usage.getConversationsCount() + 1);
        usageRepository.save(usage);
    }

    @Transactional
    public void recordAiTurn(UUID organizationId, long estimatedTokens) {
        if (organizationId == null) return;
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(organizationId).orElse(null);
        TenantMonthlyUsageEntity usage = lockOrCreateUsage(organizationId);
        long limit = sub != null && sub.getAiMonthlyLimitCredits() != null
                ? sub.getAiMonthlyLimitCredits() : 0L;
        if (limit > 0 && usage.getAiTurnsCount() >= limit) {
            throw new ApiException(
                    "Monthly AI usage limit reached (" + usage.getAiTurnsCount() + "/" + limit + "). Upgrade quota in Platform Admin.",
                    HttpStatus.PAYMENT_REQUIRED);
        }
        usage.setAiTurnsCount(usage.getAiTurnsCount() + 1);
        usage.setAiTokensUsed(usage.getAiTokensUsed() + Math.max(estimatedTokens, 0));
        usageRepository.save(usage);
    }

    @Transactional
    public void recordWhatsAppDispatch(UUID organizationId) {
        if (organizationId == null) return;
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(organizationId).orElse(null);
        TenantMonthlyUsageEntity usage = lockOrCreateUsage(organizationId);
        long limit = sub != null && sub.getMonthlyWhatsappLimit() != null
                ? sub.getMonthlyWhatsappLimit() : 0L;
        if (limit > 0 && usage.getWhatsappMessagesCount() >= limit) {
            throw new ApiException(
                    "Monthly WhatsApp messaging quota reached (" + usage.getWhatsappMessagesCount() + "/" + limit + ").",
                    HttpStatus.PAYMENT_REQUIRED);
        }
        usage.setWhatsappMessagesCount(usage.getWhatsappMessagesCount() + 1);
        usageRepository.save(usage);
    }

    @Transactional
    public void recordEmailDispatch(UUID organizationId) {
        if (organizationId == null) return;
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(organizationId).orElse(null);
        TenantMonthlyUsageEntity usage = lockOrCreateUsage(organizationId);
        long limit = sub != null && sub.getMonthlyEmailLimit() != null
                ? sub.getMonthlyEmailLimit() : 0L;
        if (limit > 0 && usage.getEmailMessagesCount() >= limit) {
            throw new ApiException(
                    "Monthly email quota reached (" + usage.getEmailMessagesCount() + "/" + limit + ").",
                    HttpStatus.PAYMENT_REQUIRED);
        }
        usage.setEmailMessagesCount(usage.getEmailMessagesCount() + 1);
        usageRepository.save(usage);
    }

    @Transactional
    public void recordVoiceSeconds(UUID organizationId, long seconds) {
        if (organizationId == null || seconds <= 0) return;
        TenantMonthlyUsageEntity usage = lockOrCreateUsage(organizationId);
        usage.setVoiceSecondsUsed(usage.getVoiceSecondsUsed() + seconds);
        usageRepository.save(usage);
    }

    @Transactional
    public void checkAndRecordStorageBytes(UUID organizationId, long bytesAdded) {
        if (organizationId == null || bytesAdded <= 0) return;
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(organizationId).orElse(null);
        TenantMonthlyUsageEntity usage = lockOrCreateUsage(organizationId);
        long maxBytes = (sub != null && sub.getStorageLimitMb() != null ? sub.getStorageLimitMb() : 2048L) * 1024L * 1024L;
        if (maxBytes > 0 && usage.getStorageBytesUsed() + bytesAdded > maxBytes) {
            throw new ApiException(
                    "Organization storage limit reached (" + (maxBytes / (1024 * 1024)) + " MB). Upgrade storage quota.",
                    HttpStatus.PAYLOAD_TOO_LARGE);
        }
        usage.setStorageBytesUsed(usage.getStorageBytesUsed() + bytesAdded);
        usageRepository.save(usage);
    }

    private TenantMonthlyUsageEntity lockOrCreateUsage(UUID organizationId) {
        String month = currentMonthKey();
        return usageRepository.findForUpdate(organizationId, month)
                .orElseGet(() -> usageRepository.save(TenantMonthlyUsageEntity.builder()
                        .id(UUID.randomUUID())
                        .organizationId(organizationId)
                        .usageMonth(month)
                        .build()));
    }
}
