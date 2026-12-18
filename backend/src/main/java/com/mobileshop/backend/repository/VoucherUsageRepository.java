package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.VoucherUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface VoucherUsageRepository extends JpaRepository<VoucherUsage, Long> {
    long countByVoucherIdAndUserIdAndStatus(Long voucherId, Long userId, String status);
    Optional<VoucherUsage> findByOrderIdAndStatus(Long orderId, String status);
    Optional<VoucherUsage> findFirstByOrderIdOrderByIdDesc(Long orderId);
    List<VoucherUsage> findByVoucherIdOrderByUsedAtDesc(Long voucherId);
}
