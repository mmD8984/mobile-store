package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

@Entity
@Table(name = "stock_transfer_serials")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTransferSerial {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "stock_transfer_item_id", nullable = false)
    private Long stockTransferItemId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "serial_id", nullable = false)
    private ProductSerial serial;

    @Column(name = "scanned_out_by")
    private Long scannedOutBy;

    @CreationTimestamp
    @Column(name = "scanned_out_at", nullable = false, updatable = false)
    private Instant scannedOutAt;

    @Column(name = "scanned_in_by")
    private Long scannedInBy;

    @Column(name = "scanned_in_at")
    private Instant scannedInAt;

    @Column(name = "is_received_verified", nullable = false)
    @Builder.Default
    private Boolean isReceivedVerified = false;
}
