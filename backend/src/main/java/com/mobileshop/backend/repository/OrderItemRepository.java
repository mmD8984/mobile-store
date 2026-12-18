package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.OrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    @Query("""
            SELECT oi FROM OrderItem oi
            JOIN FETCH oi.sku s
            JOIN FETCH s.product p
            WHERE oi.orderId = :orderId
            ORDER BY oi.id ASC
            """)
    List<OrderItem> findByOrderIdWithSku(@Param("orderId") Long orderId);

    @Query("""
            SELECT oi FROM OrderItem oi
            JOIN FETCH oi.sku s
            JOIN FETCH s.product p
            WHERE oi.orderId IN :orderIds
            ORDER BY oi.id ASC
            """)
    List<OrderItem> findByOrderIdInWithSku(@Param("orderIds") Collection<Long> orderIds);

    @Query("""
            SELECT COALESCE(SUM(oi.quantity), 0)
            FROM OrderItem oi, Order o
            WHERE oi.orderId = o.id
              AND o.userId = :userId
              AND oi.flashSaleItemId = :flashSaleItemId
              AND o.orderStatus <> 'CANCELLED'
              AND o.isSplitParent = false
            """)
    Long sumCustomerFlashSalePurchasedQty(
            @Param("userId") Long userId,
            @Param("flashSaleItemId") Long flashSaleItemId
    );

    @Query("""
            SELECT oi FROM OrderItem oi
            JOIN FETCH oi.sku s
            JOIN FETCH s.product p,
            Order o
            WHERE oi.orderId = o.id
              AND o.userId = :userId
              AND o.orderStatus = 'COMPLETED'
              AND o.isSplitParent = false
              AND (:productId IS NULL OR p.id = :productId)
            ORDER BY oi.createdAt DESC, oi.id DESC
            """)
    List<OrderItem> findCompletedOrderItemsByUserAndOptionalProduct(
            @Param("userId") Long userId,
            @Param("productId") Long productId
    );
}
