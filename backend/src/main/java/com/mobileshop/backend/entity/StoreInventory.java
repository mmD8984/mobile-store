package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

@Entity
@Table(
    name = "store_inventories",
    uniqueConstraints = @UniqueConstraint(name = "uq_store_sku_inventory", columnNames = {"store_id", "sku_id"})
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StoreInventory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sku_id", nullable = false)
    private ProductSku sku;

    @Column(name = "quantity", nullable = false)
    @Builder.Default
    private Integer quantity = 0;

    @Column(name = "reserved_quantity", nullable = false)
    @Builder.Default
    private Integer reservedQuantity = 0;

    @Column(name = "transfer_hold_quantity", nullable = false)
    @Builder.Default
    private Integer transferHoldQuantity = 0;

    @Column(name = "available_quantity", insertable = false, updatable = false)
    private Integer availableQuantity;

    /**
     * Trả về tồn kho khả dụng theo thời gian thực ngay trong cùng giao dịch Hibernate
     * (đồng bộ công thức GENERATED ALWAYS AS (quantity - reserved_quantity) STORED của PostgreSQL,
     * trong đó transfer_hold_quantity là phần con nằm trong reserved_quantity).
     */
    public Integer getAvailableQuantity() {
        int q = this.quantity != null ? this.quantity : 0;
        int r = this.reservedQuantity != null ? this.reservedQuantity : 0;
        return q - r;
    }

    @Column(name = "low_stock_threshold", nullable = false)
    @Builder.Default
    private Integer lowStockThreshold = 5;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
