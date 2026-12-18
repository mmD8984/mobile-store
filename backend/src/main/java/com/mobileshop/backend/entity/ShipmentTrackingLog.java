package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;

@Entity
@Table(name = "shipment_tracking_logs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShipmentTrackingLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shipment_id", nullable = false)
    private Long shipmentId;

    @Column(name = "webhook_event_id", length = 100, unique = true)
    private String webhookEventId;

    @Column(name = "carrier_status", length = 50, nullable = false)
    private String carrierStatus;

    @Column(name = "mapped_status", length = 30, nullable = false)
    private String mappedStatus;

    @Column(name = "location_description", length = 255)
    private String locationDescription;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "webhook_payload", columnDefinition = "jsonb")
    private Map<String, Object> webhookPayload;

    @CreationTimestamp
    @Column(name = "event_time", nullable = false)
    private Instant eventTime;
}
