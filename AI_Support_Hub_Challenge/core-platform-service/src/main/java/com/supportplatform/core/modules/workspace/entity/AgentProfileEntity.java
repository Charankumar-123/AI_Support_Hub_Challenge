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
@Table(name = "agent_profile")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentProfileEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    @Column(name = "display_name", length = 150)
    private String displayName;

    @Column(name = "max_concurrent_tickets", nullable = false)
    private Integer maxConcurrentTickets;

    @Column(name = "max_concurrent_conversations", nullable = false)
    private Integer maxConcurrentConversations;

    @Column(name = "shift_start_time", nullable = false, length = 5)
    private String shiftStartTime;

    @Column(name = "shift_end_time", nullable = false, length = 5)
    private String shiftEndTime;

    @Column(name = "timezone_id", nullable = false, length = 64)
    private String timezoneId;

    @Column(name = "working_days", nullable = false, length = 32)
    private String workingDays;

    @Column(name = "supported_languages", nullable = false, length = 120)
    private String supportedLanguages;

    @Column(name = "routing_weight", nullable = false)
    private Integer routingWeight;

    @Column(name = "auto_accept_enabled", nullable = false)
    private Boolean autoAcceptEnabled;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (id == null) id = UUID.randomUUID();
        if (maxConcurrentTickets == null) maxConcurrentTickets = 5;
        if (maxConcurrentConversations == null) maxConcurrentConversations = 3;
        if (shiftStartTime == null) shiftStartTime = "00:00";
        if (shiftEndTime == null) shiftEndTime = "23:59";
        if (timezoneId == null) timezoneId = "UTC";
        if (workingDays == null) workingDays = "MON,TUE,WED,THU,FRI,SAT,SUN";
        if (supportedLanguages == null) supportedLanguages = "en";
        if (routingWeight == null) routingWeight = 100;
        if (autoAcceptEnabled == null) autoAcceptEnabled = true;
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
