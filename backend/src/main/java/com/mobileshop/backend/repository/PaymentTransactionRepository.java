package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.PaymentTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {

    List<PaymentTransaction> findByOrderIdOrderByCreatedAtDescIdDesc(Long orderId);

    List<PaymentTransaction> findByOrderIdInOrderByCreatedAtDescIdDesc(Collection<Long> orderIds);

    Optional<PaymentTransaction> findTopByOrderIdOrderByCreatedAtDescIdDesc(Long orderId);

    Optional<PaymentTransaction> findByTransactionCode(String transactionCode);

    Optional<PaymentTransaction> findByGatewayTransactionId(String gatewayTransactionId);

    boolean existsByGatewayTransactionId(String gatewayTransactionId);
}
