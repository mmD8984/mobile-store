package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.LoyaltyTier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LoyaltyTierRepository extends JpaRepository<LoyaltyTier, Short> {
    List<LoyaltyTier> findByIsActiveTrueOrderByMinAnnualSpendAscDisplayOrderAsc();
    List<LoyaltyTier> findAllByOrderByDisplayOrderAscIdAsc();
    Optional<LoyaltyTier> findByTierCodeIgnoreCase(String tierCode);
}
