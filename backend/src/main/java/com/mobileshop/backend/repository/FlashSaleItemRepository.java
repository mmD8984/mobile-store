package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.FlashSaleItem;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface FlashSaleItemRepository extends JpaRepository<FlashSaleItem, Long> {

    @Query("""
            SELECT fi FROM FlashSaleItem fi
            JOIN FETCH fi.campaign c
            JOIN FETCH fi.sku s
            JOIN FETCH s.product p
            WHERE c.id = :campaignId
            ORDER BY fi.id ASC
            """)
    List<FlashSaleItem> findByCampaignIdWithSku(@Param("campaignId") Long campaignId);

    @Query("""
            SELECT fi FROM FlashSaleItem fi
            JOIN FETCH fi.campaign c
            JOIN FETCH fi.sku s
            WHERE s.id IN :skuIds
              AND c.status IN ('ACTIVE', 'SCHEDULED')
              AND c.startAt <= :now
              AND c.endAt > :now
              AND fi.soldQuantity < fi.quotaQuantity
            ORDER BY fi.flashSalePrice ASC, fi.id ASC
            """)
    List<FlashSaleItem> findActiveFlashItemsForSkuIds(
            @Param("skuIds") Collection<Long> skuIds,
            @Param("now") Instant now
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT fi FROM FlashSaleItem fi
            JOIN FETCH fi.campaign c
            WHERE fi.sku.id = :skuId
              AND c.status IN ('ACTIVE', 'SCHEDULED')
              AND c.startAt <= :now
              AND c.endAt > :now
              AND fi.soldQuantity < fi.quotaQuantity
            ORDER BY fi.flashSalePrice ASC, fi.id ASC
            """)
    List<FlashSaleItem> findActiveFlashItemsForSkuForUpdate(
            @Param("skuId") Long skuId,
            @Param("now") Instant now
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT fi FROM FlashSaleItem fi WHERE fi.id = :id")
    Optional<FlashSaleItem> findByIdForUpdate(@Param("id") Long id);
}
