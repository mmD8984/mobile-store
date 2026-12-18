package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.SepayWebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SepayWebhookEventRepository extends JpaRepository<SepayWebhookEvent, Long> {

    boolean existsByGatewayTransactionId(String gatewayTransactionId);

    Optional<SepayWebhookEvent> findTopByGatewayTransactionIdOrderByIdDesc(String gatewayTransactionId);

    List<SepayWebhookEvent> findByMatchedOrderIdOrderByCreatedAtDescIdDesc(Long matchedOrderId);
}
