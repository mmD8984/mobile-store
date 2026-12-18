package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.InventoryTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface InventoryTransactionRepository extends JpaRepository<InventoryTransaction, Long> {

    @Query("""
            SELECT tx FROM InventoryTransaction tx
            JOIN FETCH tx.store st
            JOIN FETCH tx.sku sk
            JOIN FETCH sk.product p
            WHERE (:storeId IS NULL OR st.id = :storeId)
              AND (:skuId IS NULL OR sk.id = :skuId)
            ORDER BY tx.createdAt DESC, tx.id DESC
            """)
    List<InventoryTransaction> findHistory(
            @Param("storeId") Long storeId,
            @Param("skuId") Long skuId
    );
}
