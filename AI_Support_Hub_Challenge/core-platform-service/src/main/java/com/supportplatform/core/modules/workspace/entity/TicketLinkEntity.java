package com.supportplatform.core.modules.workspace.entity;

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
@Table(name = "ticket_links")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketLinkEntity {

    @Id
    private UUID id;

    @Column(name = "source_ticket_id", nullable = false)
    private UUID sourceTicketId;

    @Column(name = "target_ticket_id", nullable = false)
    private UUID targetTicketId;

    @Column(name = "link_type", nullable = false, length = 32)
    private String linkType;

    @Column(name = "notes", length = 255)
    private String notes;

    @Column(name = "created_by_id", length = 64)
    private String createdById;

    @Column(name = "created_by_name", length = 120)
    private String createdByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
