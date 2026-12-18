package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Entity
@Table(name = "order_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sku_id", nullable = false)
    private ProductSku sku;

    @Column(name = "product_name_snapshot", length = 255, nullable = false)
    private String productNameSnapshot;

    @Column(name = "sku_name_snapshot", length = 255, nullable = false)
    private String skuNameSnapshot;

    @Column(name = "sku_code_snapshot", length = 80)
    private String skuCodeSnapshot;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "variant_attributes_snapshot", columnDefinition = "jsonb", nullable = false)
    @Builder.Default
    private Map<String, Object> variantAttributesSnapshot = new HashMap<>();

    @Column(name = "thumbnail_url_snapshot", length = 500)
    private String thumbnailUrlSnapshot;

    @Column(name = "requires_serial", nullable = false)
    @Builder.Default
    private Boolean requiresSerial = false;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @Column(name = "list_price", nullable = false, precision = 15, scale = 2)
    private BigDecimal listPrice;

    @Column(name = "unit_price", nullable = false, precision = 15, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "discount_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "vat_rate", nullable = false, precision = 5, scale = 2)
    @Builder.Default
    private BigDecimal vatRate = new BigDecimal("10.00");

    @Column(name = "vat_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal vatAmount = BigDecimal.ZERO;

    @Column(name = "line_total_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal lineTotalAmount;

    @Column(name = "flash_sale_item_id")
    private Long flashSaleItemId;

    @Column(name = "cross_sell_combo_id")
    private Long crossSellComboId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
