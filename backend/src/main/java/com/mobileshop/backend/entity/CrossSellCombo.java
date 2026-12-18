package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "cross_sell_combos")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CrossSellCombo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "main_product_id", nullable = false)
    private Long mainProductId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "companion_sku_id", nullable = false)
    private ProductSku companionSku;

    @Column(name = "discount_type", length = 20, nullable = false)
    @Builder.Default
    private String discountType = "PERCENTAGE";

    @Column(name = "discount_value", nullable = false, precision = 15, scale = 2)
    private BigDecimal discountValue;

    @Column(name = "max_quantity_per_order", nullable = false)
    @Builder.Default
    private Short maxQuantityPerOrder = 1;

    @Column(name = "display_order", nullable = false)
    @Builder.Default
    private Short displayOrder = 0;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
