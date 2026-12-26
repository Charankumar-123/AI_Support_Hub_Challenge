package com.supportplatform.core.modules.omnichannel.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "omnichannel_webhook_events")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OmnichannelWebhookEventEntity {

    @Id
    private UUID id;

    @Column(name = "channel_type", nullable = false, length = 32)
    private String channelType;

    @Column(name = "external_event_id", nullable = false, length = 180)
    private String externalEventId;

    @Column(name = "payload_summary", length = 500)
    private String payloadSummary;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (id == null) id = UUID.randomUUID();
        if (createdAt == null) createdAt = Instant.now();
    }
}
