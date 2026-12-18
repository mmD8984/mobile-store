package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.StockTransferItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface StockTransferItemRepository extends JpaRepository<StockTransferItem, Long> {

    @Query("""
            SELECT sti FROM StockTransferItem sti
            JOIN FETCH sti.sku s
            JOIN FETCH s.product p
            WHERE sti.stockTransferId = :transferId
            ORDER BY sti.id ASC
            """)
    List<StockTransferItem> findByStockTransferIdWithSku(@Param("transferId") Long transferId);

    @Query("""
            SELECT sti FROM StockTransferItem sti
            JOIN FETCH sti.sku s
            JOIN FETCH s.product p
            WHERE sti.stockTransferId IN :transferIds
            ORDER BY sti.id ASC
            """)
    List<StockTransferItem> findByStockTransferIdInWithSku(@Param("transferIds") Collection<Long> transferIds);
}
