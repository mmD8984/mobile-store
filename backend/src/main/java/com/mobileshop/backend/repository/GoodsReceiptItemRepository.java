package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.GoodsReceiptItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface GoodsReceiptItemRepository extends JpaRepository<GoodsReceiptItem, Long> {

    @Query("""
            SELECT gri FROM GoodsReceiptItem gri
            JOIN FETCH gri.sku s
            JOIN FETCH s.product p
            WHERE gri.goodsReceiptId = :receiptId
            ORDER BY gri.id ASC
            """)
    List<GoodsReceiptItem> findByGoodsReceiptIdWithSku(@Param("receiptId") Long receiptId);

    @Query("""
            SELECT gri FROM GoodsReceiptItem gri
            JOIN FETCH gri.sku s
            JOIN FETCH s.product p
            WHERE gri.goodsReceiptId IN :receiptIds
            ORDER BY gri.id ASC
            """)
    List<GoodsReceiptItem> findByGoodsReceiptIdInWithSku(@Param("receiptIds") Collection<Long> receiptIds);
}
