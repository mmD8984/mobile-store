package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.OrderItemSerial;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderItemSerialRepository extends JpaRepository<OrderItemSerial, Long> {

    @Query("""
            SELECT ois FROM OrderItemSerial ois
            JOIN FETCH ois.serial ps
            JOIN FETCH ps.sku s
            JOIN FETCH s.product p
            WHERE ois.orderId = :orderId
            ORDER BY ois.id ASC
            """)
    List<OrderItemSerial> findByOrderIdWithSerial(@Param("orderId") Long orderId);

    @Query("""
            SELECT ois FROM OrderItemSerial ois
            JOIN FETCH ois.serial ps
            WHERE ois.orderId IN :orderIds
            ORDER BY ois.id ASC
            """)
    List<OrderItemSerial> findByOrderIdInWithSerial(@Param("orderIds") Collection<Long> orderIds);

    @Query("""
            SELECT ois FROM OrderItemSerial ois
            JOIN FETCH ois.serial ps
            WHERE ois.orderItemId = :orderItemId
            ORDER BY ois.id ASC
            """)
    List<OrderItemSerial> findByOrderItemIdWithSerial(@Param("orderItemId") Long orderItemId);

    @Query("""
            SELECT ois FROM OrderItemSerial ois
            JOIN FETCH ois.serial ps
            WHERE ps.serialNumber = :serialNumber
            ORDER BY ois.scannedAt DESC, ois.id DESC
            """)
    List<OrderItemSerial> findBySerialNumberOrderByScannedAtDesc(@Param("serialNumber") String serialNumber);

    Optional<OrderItemSerial> findByOrderItemIdAndSerial_Id(Long orderItemId, Long serialId);

    @Modifying
    @Query("DELETE FROM OrderItemSerial ois WHERE ois.orderId = :orderId")
    int deleteByOrderId(@Param("orderId") Long orderId);
}
