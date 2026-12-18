package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.ProductSerial;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProductSerialRepository extends JpaRepository<ProductSerial, Long> {

    @Query("""
            SELECT ps FROM ProductSerial ps
            JOIN FETCH ps.sku s
            JOIN FETCH s.product p
            WHERE ps.serialNumber = :serialNumber
            """)
    Optional<ProductSerial> findBySerialNumberWithSkuAndProduct(@Param("serialNumber") String serialNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT ps FROM ProductSerial ps
            JOIN FETCH ps.sku s
            JOIN FETCH s.product p
            WHERE ps.serialNumber = :serialNumber
            """)
    Optional<ProductSerial> findBySerialNumberForUpdate(@Param("serialNumber") String serialNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT ps FROM ProductSerial ps
            JOIN FETCH ps.sku s
            JOIN FETCH s.product p
            WHERE ps.serialNumber IN :serialNumbers
            ORDER BY ps.serialNumber ASC
            """)
    List<ProductSerial> findBySerialNumberInForUpdate(@Param("serialNumbers") Collection<String> serialNumbers);

    @Query("SELECT ps.serialNumber FROM ProductSerial ps WHERE ps.serialNumber IN :serialNumbers")
    List<String> findExistingSerialNumbers(@Param("serialNumbers") Collection<String> serialNumbers);

    @Query("""
            SELECT ps FROM ProductSerial ps
            JOIN FETCH ps.sku s
            WHERE ps.goodsReceiptId = :receiptId
            ORDER BY ps.id ASC
            """)
    List<ProductSerial> findByGoodsReceiptIdWithSku(@Param("receiptId") Long receiptId);

    @Query("""
            SELECT ps FROM ProductSerial ps
            JOIN FETCH ps.sku s
            WHERE ps.currentStoreId = :storeId AND s.id = :skuId AND ps.status = 'IN_STOCK'
            ORDER BY ps.id ASC
            """)
    List<ProductSerial> findAvailableSerialsByStoreAndSku(
            @Param("storeId") Long storeId,
            @Param("skuId") Long skuId
    );

    @Query("""
            SELECT ps FROM ProductSerial ps
            JOIN FETCH ps.sku s
            JOIN FETCH s.product p
            WHERE ps.soldToUserId = :userId
            ORDER BY ps.soldAt DESC, ps.id DESC
            """)
    List<ProductSerial> findBySoldToUserIdWithDetails(@Param("userId") Long userId);
}
