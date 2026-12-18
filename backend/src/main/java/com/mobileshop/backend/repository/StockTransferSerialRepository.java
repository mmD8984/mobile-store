package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.StockTransferSerial;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface StockTransferSerialRepository extends JpaRepository<StockTransferSerial, Long> {

    @Query("""
            SELECT sts FROM StockTransferSerial sts
            JOIN FETCH sts.serial ps
            WHERE sts.stockTransferItemId IN :itemIds
            ORDER BY sts.id ASC
            """)
    List<StockTransferSerial> findByStockTransferItemIdInWithSerial(@Param("itemIds") Collection<Long> itemIds);

    @Query("""
            SELECT sts FROM StockTransferSerial sts
            JOIN FETCH sts.serial ps
            WHERE sts.stockTransferItemId = :itemId AND ps.serialNumber = :serialNumber
            """)
    Optional<StockTransferSerial> findByItemIdAndSerialNumber(
            @Param("itemId") Long itemId,
            @Param("serialNumber") String serialNumber
    );
}
