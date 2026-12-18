package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.PwaPushSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PwaPushSubscriptionRepository extends JpaRepository<PwaPushSubscription, Long> {
    List<PwaPushSubscription> findByUserIdAndIsActiveTrue(Long userId);
    Optional<PwaPushSubscription> findByEndpoint(String endpoint);
}
