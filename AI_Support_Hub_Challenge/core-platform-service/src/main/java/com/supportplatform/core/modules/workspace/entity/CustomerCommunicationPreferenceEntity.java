package com.supportplatform.core.modules.workspace.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "customer_communication_preferences")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomerCommunicationPreferenceEntity {

    @Id
    private UUID id;

    @Column(name = "customer_id", nullable = false, unique = true)
    private UUID customerId;

    @Column(name = "email_opt_in", nullable = false)
    private Boolean emailOptIn;

    @Column(name = "whatsapp_opt_in", nullable = false)
    private Boolean whatsappOptIn;

    @Column(name = "sms_opt_in", nullable = false)
    private Boolean smsOptIn;

    @Column(name = "voice_callback_opt_in", nullable = false)
    private Boolean voiceCallbackOptIn;

    @Column(name = "preferred_channel", nullable = false, length = 32)
    private String preferredChannel;

    @Column(name = "preferred_language", nullable = false, length = 16)
    private String preferredLanguage;

    @Column(name = "quiet_hours_start", length = 5)
    private String quietHoursStart;

    @Column(name = "quiet_hours_end", length = 5)
    private String quietHoursEnd;

    @Column(name = "consent_source", nullable = false, length = 64)
    private String consentSource;

    @Column(name = "consent_recorded_at", nullable = false)
    private Instant consentRecordedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (id == null) id = UUID.randomUUID();
        if (emailOptIn == null) emailOptIn = true;
        if (whatsappOptIn == null) whatsappOptIn = true;
        if (smsOptIn == null) smsOptIn = true;
        if (voiceCallbackOptIn == null) voiceCallbackOptIn = true;
        if (preferredChannel == null || preferredChannel.isBlank()) preferredChannel = "WEB_TEXT_CHAT";
        if (preferredLanguage == null || preferredLanguage.isBlank()) preferredLanguage = "en";
        if (consentSource == null || consentSource.isBlank()) consentSource = "CHANNEL_INTERACTION";
        if (consentRecordedAt == null) consentRecordedAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
