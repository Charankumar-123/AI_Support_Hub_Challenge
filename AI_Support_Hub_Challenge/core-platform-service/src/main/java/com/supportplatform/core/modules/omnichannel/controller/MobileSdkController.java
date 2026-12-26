package com.supportplatform.core.modules.omnichannel.controller;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.NormalizedInboundMessage;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.service.OmnichannelOrchestrationService;
import com.supportplatform.core.modules.omnichannel.service.UnifiedCustomerIdentityService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CommunicationPreferencesDto;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.UnifiedCustomerHistoryDto;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.service.CustomerConsentService;
import jakarta.validation.Valid;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Mobile App SDK Integration REST API for Android (Kotlin), iOS (Swift), and Flutter clients.
 * Resolves unified customer identity, correlates cross-channel history, and honors consent opt-ins.
 */
@RestController
@RequestMapping("/api/v1/public/mobile/{tenantKey}")
@RequiredArgsConstructor
public class MobileSdkController {

    private final OmnichannelOrchestrationService orchestrationService;
    private final UnifiedCustomerIdentityService identityService;
    private final CustomerConsentService consentService;
    private final CustomerRepository customerRepository;

    @PostMapping("/sessions")
    public APIResponse<UnifiedCustomerHistoryDto> initMobileSession(
            @PathVariable String tenantKey,
            @RequestBody MobileSessionInitRequest req) {
        return inTenant(tenantKey, () -> {
            var resolved = identityService.resolveOrLinkCustomer(NormalizedInboundMessage.builder()
                    .tenantKey(tenantKey)
                    .channelType(ChannelType.MOBILE_SDK)
                    .senderHandle(req.getCustomerHandle())
                    .senderName(req.getCustomerName() != null ? req.getCustomerName() : "Mobile App User")
                    .normalizedText("")
                    .preAuthenticatedSession(req.getAppSessionToken() != null && !req.getAppSessionToken().isBlank())
                    .build());
            if (req.getSecondaryEmail() != null && !req.getSecondaryEmail().isBlank()) {
                identityService.linkSecondaryIdentity(
                        resolved.customerId(), ChannelType.EMAIL, req.getSecondaryEmail(), "SESSION_LINKED");
            }
            if (req.getSecondaryPhone() != null && !req.getSecondaryPhone().isBlank()) {
                identityService.linkSecondaryIdentity(
                        resolved.customerId(), ChannelType.TELEPHONE_CALL, req.getSecondaryPhone(), "SESSION_LINKED");
            }
            if (req.getPreferredLanguage() != null) {
                consentService.updatePreferences(
                        resolved.customerId(),
                        CommunicationPreferencesDto.builder()
                                .preferredLanguage(req.getPreferredLanguage())
                                .preferredChannel("MOBILE_SDK")
                                .build(),
                        "MOBILE_SDK_INIT");
            }
            return APIResponse.ok("Mobile SDK session initialized.", 200,
                    identityService.buildUnifiedCustomerHistory(resolved.customerId()));
        });
    }

    @PostMapping("/messages")
    public APIResponse<OmnichannelReplyResponseDto> sendMobileMessage(
            @PathVariable String tenantKey,
            @Valid @RequestBody InboundChannelRequestDto req) {
        OrganizationEntity org = orchestrationService.resolveActiveOrg(tenantKey);
        TenantContextHolder.setTenantSchema(org.getTenantSchema());
        try {
            return APIResponse.ok("Mobile SDK message processed.", 200,
                    orchestrationService.handleInboundMessage(org, ChannelType.MOBILE_SDK, req));
        } finally {
            TenantContextHolder.clear();
        }
    }

    @GetMapping("/history")
    public APIResponse<UnifiedCustomerHistoryDto> getUnifiedHistory(
            @PathVariable String tenantKey,
            @RequestParam("handle") String handle) {
        return inTenant(tenantKey, () -> {
            UUID customerId = requireCustomerIdByHandle(handle);
            return APIResponse.ok("Unified cross-channel history loaded.", 200,
                    identityService.buildUnifiedCustomerHistory(customerId));
        });
    }

    @PutMapping("/preferences")
    public APIResponse<CommunicationPreferencesDto> updateCommunicationPreferences(
            @PathVariable String tenantKey,
            @RequestParam("handle") String handle,
            @RequestBody CommunicationPreferencesDto preferences) {
        return inTenant(tenantKey, () -> {
            UUID customerId = requireCustomerIdByHandle(handle);
            return APIResponse.ok("Communication preferences updated.", 200,
                    consentService.updatePreferences(customerId, preferences, "CUSTOMER_PREFERENCE_CENTER"));
        });
    }

    private UUID requireCustomerIdByHandle(String handle) {
        if (handle == null || handle.isBlank()) {
            throw new ApiException("handle is required.", HttpStatus.BAD_REQUEST);
        }
        String normalized = identityService.normalizeHandle(ChannelType.MOBILE_SDK, handle);
        return customerRepository.findFirstByHandle(normalized)
                .map(CustomerEntity::getId)
                .orElseThrow(() -> new ApiException("Customer profile not found.", HttpStatus.NOT_FOUND));
    }

    private <T> T inTenant(String tenantKey, Supplier<T> action) {
        OrganizationEntity org = orchestrationService.resolveActiveOrg(tenantKey);
        TenantContextHolder.setTenantSchema(org.getTenantSchema());
        try {
            return action.get();
        } finally {
            TenantContextHolder.clear();
        }
    }

    @Data
    public static class MobileSessionInitRequest {
        private String customerHandle;
        private String customerName;
        private String appSessionToken;
        private String secondaryEmail;
        private String secondaryPhone;
        private String preferredLanguage;
    }
}
