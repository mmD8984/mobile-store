package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.LoyaltyTier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface LoyaltyTierRepository extends JpaRepository<LoyaltyTier, Short> {
    List<LoyaltyTier> findByIsActiveTrueOrderByMinAnnualSpendAscDisplayOrderAsc();
    List<LoyaltyTier> findAllByOrderByDisplayOrderAscIdAsc();
}
