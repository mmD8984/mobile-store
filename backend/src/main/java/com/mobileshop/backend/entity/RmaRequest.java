package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "rma_requests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RmaRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "rma_code", length = 40, nullable = false, unique = true)
    private String rmaCode;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "order_item_id", nullable = false)
    private Long orderItemId;

    @Column(name = "user_id")
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(name = "handled_by_staff_id", nullable = false)
    private Long handledByStaffId;

    @Column(name = "rma_type", length = 30, nullable = false)
    private String rmaType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "returned_sku_id", nullable = false)
    private ProductSku returnedSku;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "returned_serial_id")
    private ProductSerial returnedSerial;

    @Column(name = "defect_reason", columnDefinition = "TEXT", nullable = false)
    private String defectReason;

    @Column(name = "technical_assessment", columnDefinition = "TEXT")
    private String technicalAssessment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "replacement_sku_id")
    private ProductSku replacementSku;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "replacement_serial_id")
    private ProductSerial replacementSerial;

    @Column(name = "price_difference_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal priceDifferenceAmount = BigDecimal.ZERO;

    @Column(name = "refund_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal refundAmount = BigDecimal.ZERO;

    @Column(name = "status", length = 20, nullable = false)
    @Builder.Default
    private String status = "PENDING";

    @Column(name = "completed_at")
    private Instant completedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
