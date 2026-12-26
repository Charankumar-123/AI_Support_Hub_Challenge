package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CommunicationPreferencesDto;
import com.supportplatform.core.modules.workspace.entity.CustomerCommunicationPreferenceEntity;
import com.supportplatform.core.modules.workspace.repository.CustomerCommunicationPreferenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Manages customer omnichannel opt-in consent and notification preferences.
 */
@Service
@RequiredArgsConstructor
public class CustomerConsentService {

    private final CustomerCommunicationPreferenceRepository preferenceRepository;

    @Transactional
    public CustomerCommunicationPreferenceEntity getOrInitEntity(UUID customerId, String defaultChannel) {
        return preferenceRepository.findByCustomerId(customerId)
                .orElseGet(() -> preferenceRepository.save(CustomerCommunicationPreferenceEntity.builder()
                        .customerId(customerId)
                        .emailOptIn(true)
                        .whatsappOptIn(true)
                        .smsOptIn(true)
                        .voiceCallbackOptIn(true)
                        .preferredChannel(defaultChannel != null && !defaultChannel.isBlank() ? defaultChannel : "WEB_TEXT_CHAT")
                        .preferredLanguage("en")
                        .consentSource("CHANNEL_INTERACTION")
                        .build()));
    }

    @Transactional
    public CommunicationPreferencesDto getPreferencesDto(UUID customerId) {
        return toDto(getOrInitEntity(customerId, "WEB_TEXT_CHAT"));
    }

    @Transactional
    public CommunicationPreferencesDto updatePreferences(
            UUID customerId,
            CommunicationPreferencesDto req,
            String consentSource) {
        CustomerCommunicationPreferenceEntity pref = getOrInitEntity(customerId, "WEB_TEXT_CHAT");
        if (req.getEmailOptIn() != null) pref.setEmailOptIn(req.getEmailOptIn());
        if (req.getWhatsappOptIn() != null) pref.setWhatsappOptIn(req.getWhatsappOptIn());
        if (req.getSmsOptIn() != null) pref.setSmsOptIn(req.getSmsOptIn());
        if (req.getVoiceCallbackOptIn() != null) pref.setVoiceCallbackOptIn(req.getVoiceCallbackOptIn());
        if (req.getPreferredChannel() != null && !req.getPreferredChannel().isBlank()) {
            pref.setPreferredChannel(req.getPreferredChannel().trim().toUpperCase());
        }
        if (req.getPreferredLanguage() != null && !req.getPreferredLanguage().isBlank()) {
            pref.setPreferredLanguage(req.getPreferredLanguage().trim());
        }
        if (req.getQuietHoursStart() != null) pref.setQuietHoursStart(req.getQuietHoursStart().isBlank() ? null : req.getQuietHoursStart().trim());
        if (req.getQuietHoursEnd() != null) pref.setQuietHoursEnd(req.getQuietHoursEnd().isBlank() ? null : req.getQuietHoursEnd().trim());
        if (consentSource != null && !consentSource.isBlank()) {
            pref.setConsentSource(consentSource);
        }
        pref.setConsentRecordedAt(Instant.now());
        return toDto(preferenceRepository.save(pref));
    }

    @Transactional(readOnly = true)
    public boolean isOutboundChannelPermitted(UUID customerId, String channelType) {
        var opt = preferenceRepository.findByCustomerId(customerId);
        if (opt.isEmpty()) {
            return true;
        }
        CustomerCommunicationPreferenceEntity pref = opt.get();
        return switch (channelType.toUpperCase()) {
            case "EMAIL" -> Boolean.TRUE.equals(pref.getEmailOptIn());
            case "WHATSAPP" -> Boolean.TRUE.equals(pref.getWhatsappOptIn());
            case "SMS" -> Boolean.TRUE.equals(pref.getSmsOptIn());
            case "VOICE_CALLBACK", "TELEPHONE_CALL" -> Boolean.TRUE.equals(pref.getVoiceCallbackOptIn());
            default -> true;
        };
    }

    private CommunicationPreferencesDto toDto(CustomerCommunicationPreferenceEntity e) {
        return CommunicationPreferencesDto.builder()
                .emailOptIn(Boolean.TRUE.equals(e.getEmailOptIn()))
                .whatsappOptIn(Boolean.TRUE.equals(e.getWhatsappOptIn()))
                .smsOptIn(Boolean.TRUE.equals(e.getSmsOptIn()))
                .voiceCallbackOptIn(Boolean.TRUE.equals(e.getVoiceCallbackOptIn()))
                .preferredChannel(e.getPreferredChannel())
                .preferredLanguage(e.getPreferredLanguage())
                .quietHoursStart(e.getQuietHoursStart())
                .quietHoursEnd(e.getQuietHoursEnd())
                .consentSource(e.getConsentSource())
                .consentRecordedAtUtc(e.getConsentRecordedAt() != null ? e.getConsentRecordedAt().toString() : null)
                .build();
    }
}
