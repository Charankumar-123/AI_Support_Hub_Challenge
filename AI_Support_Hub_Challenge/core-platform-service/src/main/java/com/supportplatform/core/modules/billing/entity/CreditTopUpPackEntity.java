package com.supportplatform.core.modules.billing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "credit_topup_packs", schema = "public")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreditTopUpPackEntity {

    @Id
    @Column(name = "pack_code", length = 32)
    private String packCode;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "credits", nullable = false)
    private Long credits;

    @Column(name = "price_paise", nullable = false)
    private Long pricePaise;

    @Column(name = "price_usd", nullable = false)
    private Integer priceUsd;

    @Column(name = "bonus_percentage", nullable = false)
    private Integer bonusPercentage;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive;

    @Column(name = "updated_at")
    private java.time.Instant updatedAt;
}
