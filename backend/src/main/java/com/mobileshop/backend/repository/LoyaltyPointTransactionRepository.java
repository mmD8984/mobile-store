package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.LoyaltyPointTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface LoyaltyPointTransactionRepository extends JpaRepository<LoyaltyPointTransaction, Long> {
    List<LoyaltyPointTransaction> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);
    boolean existsByOrderIdAndTransactionType(Long orderId, String transactionType);
}
