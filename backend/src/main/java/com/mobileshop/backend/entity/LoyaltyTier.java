package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "loyalty_tiers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoyaltyTier {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Short id;

    @Column(name = "tier_code", length = 30, nullable = false, unique = true)
    private String tierCode;

    @Column(name = "name", length = 100, nullable = false)
    private String name;

    @Column(name = "min_annual_spend", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal minAnnualSpend = BigDecimal.ZERO;

    @Column(name = "earn_rate_percent", nullable = false, precision = 5, scale = 2)
    @Builder.Default
    private BigDecimal earnRatePercent = new BigDecimal("1.00");

    @Column(name = "tier_discount_percent", nullable = false, precision = 5, scale = 2)
    @Builder.Default
    private BigDecimal tierDiscountPercent = BigDecimal.ZERO;

    @Column(name = "benefits_description", columnDefinition = "TEXT")
    private String benefitsDescription;

    @Column(name = "display_order", nullable = false)
    @Builder.Default
    private Short displayOrder = 1;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
