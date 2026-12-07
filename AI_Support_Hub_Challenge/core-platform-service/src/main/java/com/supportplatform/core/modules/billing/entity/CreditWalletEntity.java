package com.supportplatform.core.modules.billing.entity;

import com.supportplatform.core.global.entity.CommonAuditEntity;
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
import java.util.UUID;

@Entity
@Table(name = "credit_wallets", schema = "public")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreditWalletEntity extends CommonAuditEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "organization_id", nullable = false, unique = true)
    private UUID organizationId;

    @Column(name = "available_credits", nullable = false, precision = 12, scale = 2)
    private BigDecimal availableCredits;

    @Column(name = "reserved_credits", nullable = false, precision = 12, scale = 2)
    private BigDecimal reservedCredits;

    @Column(name = "lifetime_granted_credits", nullable = false, precision = 12, scale = 2)
    private BigDecimal lifetimeGrantedCredits;

    @Column(name = "lifetime_consumed_credits", nullable = false, precision = 12, scale = 2)
    private BigDecimal lifetimeConsumedCredits;

    @Column(name = "auto_recharge_enabled", nullable = false)
    private Boolean autoRechargeEnabled;

    @Column(name = "auto_recharge_threshold", nullable = false, precision = 12, scale = 2)
    private BigDecimal autoRechargeThreshold;

    @Column(name = "auto_recharge_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal autoRechargeAmount;
}
