package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.LoyaltyPointTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LoyaltyPointTransactionRepository extends JpaRepository<LoyaltyPointTransaction, Long> {
    List<LoyaltyPointTransaction> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);
    boolean existsByOrderIdAndTransactionType(Long orderId, String transactionType);
    Optional<LoyaltyPointTransaction> findFirstByOrderIdAndTransactionType(Long orderId, String transactionType);
    List<LoyaltyPointTransaction> findByOrderIdOrderByCreatedAtAsc(Long orderId);
}
