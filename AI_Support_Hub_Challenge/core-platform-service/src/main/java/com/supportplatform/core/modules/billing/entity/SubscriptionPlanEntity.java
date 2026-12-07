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
@Table(name = "subscription_plans", schema = "public")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionPlanEntity {

    @Id
    @Column(name = "plan_code", length = 32)
    private String planCode;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "tagline", nullable = false, length = 255)
    private String tagline;

    @Column(name = "monthly_price_paise", nullable = false)
    private Long monthlyPricePaise;

    @Column(name = "annual_price_paise", nullable = false)
    private Long annualPricePaise;

    @Column(name = "monthly_price_usd", nullable = false)
    private Integer monthlyPriceUsd;

    @Column(name = "included_monthly_credits", nullable = false)
    private Long includedMonthlyCredits;

    @Column(name = "max_agent_seats", nullable = false)
    private Integer maxAgentSeats;

    @Column(name = "entitlements", nullable = false, length = 500)
    private String entitlements;

    @Column(name = "highlight_badge", length = 64)
    private String highlightBadge;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive;

    @Column(name = "updated_at")
    private java.time.Instant updatedAt;
}
