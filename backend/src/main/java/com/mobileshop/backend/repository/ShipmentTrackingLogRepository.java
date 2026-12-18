package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.ShipmentTrackingLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ShipmentTrackingLogRepository extends JpaRepository<ShipmentTrackingLog, Long> {
    boolean existsByWebhookEventId(String webhookEventId);
    Optional<ShipmentTrackingLog> findByWebhookEventId(String webhookEventId);
    List<ShipmentTrackingLog> findByShipmentIdOrderByEventTimeDescIdDesc(Long shipmentId);
}
