package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.FlashSaleCampaign;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@Repository
public interface FlashSaleCampaignRepository extends JpaRepository<FlashSaleCampaign, Long> {

    @Query("""
            SELECT c FROM FlashSaleCampaign c
            WHERE c.status IN ('ACTIVE', 'SCHEDULED')
              AND c.startAt <= :now
              AND c.endAt > :now
            ORDER BY c.endAt ASC, c.id ASC
            """)
    List<FlashSaleCampaign> findCurrentlyLiveCampaigns(@Param("now") Instant now);

    List<FlashSaleCampaign> findAllByOrderByStartAtDescIdDesc();
}
