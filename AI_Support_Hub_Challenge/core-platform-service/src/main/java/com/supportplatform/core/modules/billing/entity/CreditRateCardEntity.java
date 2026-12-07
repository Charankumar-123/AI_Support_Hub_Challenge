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

import java.math.BigDecimal;

@Entity
@Table(name = "credit_rate_cards", schema = "public")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreditRateCardEntity {

    @Id
    @Column(name = "usage_category", length = 64)
    private String usageCategory;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(name = "credits_per_unit", nullable = false, precision = 10, scale = 2)
    private BigDecimal creditsPerUnit;

    @Column(name = "unit_label", nullable = false, length = 64)
    private String unitLabel;

    @Column(name = "charge_policy", nullable = false, length = 200)
    private String chargePolicy;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive;

    @Column(name = "updated_at")
    private java.time.Instant updatedAt;
}
