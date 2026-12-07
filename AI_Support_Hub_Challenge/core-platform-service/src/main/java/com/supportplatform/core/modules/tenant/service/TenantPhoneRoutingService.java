package com.supportplatform.core.modules.tenant.service;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.entity.TenantPhoneNumberEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantPhoneNumberRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Control-plane E.164 phone number directory mapping dialed Twilio/Exotel/WhatsApp numbers
 * uniquely to an organization's tenantKey for global multi-tenant webhook routing.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenantPhoneRoutingService {

    private static final Pattern E164_PATTERN = Pattern.compile("^\\+[1-9]\\d{6,14}$");

    private final TenantPhoneNumberRepository phoneNumberRepository;
    private final OrganizationRepository organizationRepository;

    public String normalizeAndValidateE164(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return null;
        }
        String cleaned = rawPhone.trim()
                .replace("whatsapp:", "")
                .replaceAll("[\\s\\-().]", "");
        if (!E164_PATTERN.matcher(cleaned).matches()) {
            throw new ApiException(
                    "Phone number must be in international E.164 format (e.g. +14155550101 or +918045670001).",
                    HttpStatus.BAD_REQUEST);
        }
        return cleaned;
    }

    @Transactional
    public String syncChannelPhoneNumber(
            UUID organizationId, String channelType, String rawPhone, String providerName, boolean active) {
        String normalizedChannel = channelType.trim().toUpperCase();
        if (!"TELEPHONE_CALL".equals(normalizedChannel) && !"WHATSAPP".equals(normalizedChannel)) {
            return rawPhone;
        }

        List<TenantPhoneNumberEntity> existingForChannel =
                phoneNumberRepository.findByOrganizationIdAndChannelType(organizationId, normalizedChannel);

        if (rawPhone == null || rawPhone.isBlank()) {
            if (!existingForChannel.isEmpty()) {
                phoneNumberRepository.deleteAll(existingForChannel);
            }
            return null;
        }

        String normalizedPhone = normalizeAndValidateE164(rawPhone);

        Optional<TenantPhoneNumberEntity> existingOwner = phoneNumberRepository.findById(normalizedPhone);
        if (existingOwner.isPresent() && !existingOwner.get().getOrganizationId().equals(organizationId)) {
            throw new ApiException(
                    "Phone number " + normalizedPhone + " is already assigned to another organization.",
                    HttpStatus.CONFLICT);
        }

        // Remove any old number previously assigned to this org + channel if it changed
        existingForChannel.stream()
                .filter(e -> !e.getPhoneNumberE164().equals(normalizedPhone))
                .forEach(phoneNumberRepository::delete);

        OrganizationEntity org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));

        TenantPhoneNumberEntity mapping = existingOwner.orElseGet(() -> TenantPhoneNumberEntity.builder()
                .phoneNumberE164(normalizedPhone)
                .organizationId(organizationId)
                .build());
        mapping.setTenantKey(org.getTenantKey());
        mapping.setChannelType(normalizedChannel);
        mapping.setProviderName(providerName != null && !providerName.isBlank() ? providerName.trim() : "TWILIO");
        mapping.setIsActive(active);
        phoneNumberRepository.save(mapping);

        log.info("Synced phone route: phone={}, tenantKey={}, channel={}, active={}",
                normalizedPhone, org.getTenantKey(), normalizedChannel, active);
        return normalizedPhone;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> resolveTenantByPhone(String rawPhone) {
        String normalized = normalizeAndValidateE164(rawPhone);
        if (normalized == null) {
            throw new ApiException("Dialed phone number is required.", HttpStatus.BAD_REQUEST);
        }
        TenantPhoneNumberEntity mapping = phoneNumberRepository.findByPhoneNumberE164AndIsActiveTrue(normalized)
                .orElseThrow(() -> new ApiException("No active organization mapped to phone " + normalized, HttpStatus.NOT_FOUND));
        return Map.of(
                "phoneNumberE164", mapping.getPhoneNumberE164(),
                "organizationId", mapping.getOrganizationId().toString(),
                "tenantKey", mapping.getTenantKey(),
                "channelType", mapping.getChannelType(),
                "providerName", mapping.getProviderName()
        );
    }
}
