package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.CrossSellCombo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CrossSellComboRepository extends JpaRepository<CrossSellCombo, Long> {

    @Query("""
            SELECT c FROM CrossSellCombo c
            JOIN FETCH c.companionSku s
            JOIN FETCH s.product p
            WHERE c.mainProductId = :mainProductId
              AND c.isActive = true
              AND s.isActive = true
              AND p.isActive = true
            ORDER BY c.displayOrder ASC, c.id ASC
            """)
    List<CrossSellCombo> findActiveCombosByMainProductId(@Param("mainProductId") Long mainProductId);

    @Query("""
            SELECT c FROM CrossSellCombo c
            JOIN FETCH c.companionSku s
            JOIN FETCH s.product p
            WHERE c.mainProductId = :mainProductId
            ORDER BY c.displayOrder ASC, c.id ASC
            """)
    List<CrossSellCombo> findAllCombosByMainProductIdAdmin(@Param("mainProductId") Long mainProductId);

    @Query("""
            SELECT c FROM CrossSellCombo c
            JOIN FETCH c.companionSku s
            JOIN FETCH s.product p
            WHERE c.id IN :ids
            """)
    List<CrossSellCombo> findByIdInWithCompanion(@Param("ids") Collection<Long> ids);

    Optional<CrossSellCombo> findByMainProductIdAndCompanionSku_Id(Long mainProductId, Long companionSkuId);
}
