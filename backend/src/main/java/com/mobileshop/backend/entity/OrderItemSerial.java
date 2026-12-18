package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

@Entity
@Table(name = "order_item_serials")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderItemSerial {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "order_item_id", nullable = false)
    private Long orderItemId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "serial_id", nullable = false)
    private ProductSerial serial;

    @Column(name = "serial_status", length = 30, nullable = false)
    @Builder.Default
    private String serialStatus = "RESERVED_ORDER";

    @Column(name = "replaced_by_serial_id")
    private Long replacedBySerialId;

    @Column(name = "scanned_by_staff_id")
    private Long scannedByStaffId;

    @CreationTimestamp
    @Column(name = "scanned_at", nullable = false, updatable = false)
    private Instant scannedAt;
}
