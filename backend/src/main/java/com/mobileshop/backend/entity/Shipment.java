package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "shipments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Shipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false, unique = true)
    private Long orderId;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "carrier_code", length = 30, nullable = false)
    private String carrierCode;

    @Column(name = "tracking_code", length = 80, unique = true)
    private String trackingCode;

    @Column(name = "shipping_label_url", length = 500)
    private String shippingLabelUrl;

    @Column(name = "total_weight_grams", nullable = false)
    @Builder.Default
    private Integer totalWeightGrams = 250;

    @Column(name = "cod_collect_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal codCollectAmount = BigDecimal.ZERO;

    @Column(name = "carrier_shipping_fee", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal carrierShippingFee = BigDecimal.ZERO;

    @Column(name = "shipment_status", length = 30, nullable = false)
    @Builder.Default
    private String shipmentStatus = "READY_TO_PICK";

    @Column(name = "pushed_by_staff_id")
    private Long pushedByStaffId;

    @Column(name = "pushed_at")
    private Instant pushedAt;

    @Column(name = "picked_up_at")
    private Instant pickedUpAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
