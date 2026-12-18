package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

@Entity
@Table(name = "product_serials")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductSerial {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "serial_number", length = 30, nullable = false, unique = true)
    private String serialNumber;

    @Column(name = "is_imei_luhn_valid", nullable = false)
    @Builder.Default
    private Boolean isImeiLuhnValid = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sku_id", nullable = false)
    private ProductSku sku;

    @Column(name = "current_store_id")
    private Long currentStoreId;

    @Column(name = "goods_receipt_id")
    private Long goodsReceiptId;

    @Column(name = "status", length = 30, nullable = false)
    @Builder.Default
    private String status = "IN_STOCK";

    @Column(name = "sold_store_id")
    private Long soldStoreId;

    @Column(name = "sold_to_user_id")
    private Long soldToUserId;

    @Column(name = "customer_phone", length = 20)
    private String customerPhone;

    @Column(name = "customer_name", length = 150)
    private String customerName;

    @Column(name = "sold_at")
    private Instant soldAt;

    @Column(name = "warranty_months", nullable = false)
    @Builder.Default
    private Short warrantyMonths = 12;

    @Column(name = "warranty_activated_at")
    private Instant warrantyActivatedAt;

    @Column(name = "warranty_expires_at")
    private Instant warrantyExpiresAt;

    @Column(name = "warranty_status", length = 30, nullable = false)
    @Builder.Default
    private String warrantyStatus = "NOT_ACTIVATED";

    @Column(name = "replaced_by_serial_id")
    private Long replacedBySerialId;

    @Column(name = "note", columnDefinition = "TEXT")
    private String note;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
