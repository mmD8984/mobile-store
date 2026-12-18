package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.Order;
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
public interface OrderRepository extends JpaRepository<Order, Long> {

    @Query("""
            SELECT o FROM Order o
            LEFT JOIN FETCH o.store st
            WHERE o.userId = :userId
            ORDER BY o.createdAt DESC, o.id DESC
            """)
    List<Order> findByUserIdWithStore(@Param("userId") Long userId);

    @Query("""
            SELECT o FROM Order o
            LEFT JOIN FETCH o.store st
            WHERE o.id = :id
            """)
    Optional<Order> findByIdWithStore(@Param("id") Long id);

    @Query("""
            SELECT o FROM Order o
            LEFT JOIN FETCH o.store st
            WHERE UPPER(o.orderCode) = UPPER(:orderCode)
            """)
    Optional<Order> findByOrderCodeWithStore(@Param("orderCode") String orderCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT o FROM Order o
            LEFT JOIN FETCH o.store st
            WHERE o.id = :id
            """)
    Optional<Order> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT o FROM Order o
            LEFT JOIN FETCH o.store st
            WHERE UPPER(o.orderCode) = UPPER(:orderCode)
            """)
    Optional<Order> findByOrderCodeForUpdate(@Param("orderCode") String orderCode);

    @Query("""
            SELECT o FROM Order o
            LEFT JOIN FETCH o.store st
            WHERE o.parentOrderId = :parentOrderId
            ORDER BY o.id ASC
            """)
    List<Order> findByParentOrderIdWithStore(@Param("parentOrderId") Long parentOrderId);

    @Query("""
            SELECT o FROM Order o
            LEFT JOIN FETCH o.store st
            WHERE o.parentOrderId IN :parentOrderIds
            ORDER BY o.id ASC
            """)
    List<Order> findByParentOrderIdInWithStore(@Param("parentOrderIds") Collection<Long> parentOrderIds);

    @Query("""
            SELECT o FROM Order o
            LEFT JOIN FETCH o.store st
            WHERE (:storeId IS NULL OR st.id = :storeId)
            ORDER BY o.createdAt DESC, o.id DESC
            """)
    List<Order> findAllByOptionalStoreId(@Param("storeId") Long storeId);

    @Query("""
            SELECT COUNT(o) FROM Order o
            WHERE o.store.id = :storeId
              AND o.orderStatus IN :activeStatuses
            """)
    long countByStoreIdAndOrderStatusIn(
            @Param("storeId") Long storeId,
            @Param("activeStatuses") Collection<String> activeStatuses
    );

    @Query("""
            SELECT o FROM Order o
            LEFT JOIN FETCH o.store st
            WHERE o.orderStatus = 'PENDING'
              AND o.paymentStatus IN ('UNPAID', 'PENDING')
              AND o.paymentExpiresAt IS NOT NULL
              AND o.paymentExpiresAt < :now
            ORDER BY o.id ASC
            """)
    List<Order> findExpiredUnpaidOnlineOrders(@Param("now") Instant now);

    @Query("""
            SELECT o FROM Order o
            LEFT JOIN FETCH o.store st
            WHERE o.orderChannel = 'CLICK_AND_COLLECT'
              AND o.orderStatus IN ('PENDING', 'CONFIRMED', 'PREPARING', 'READY_FOR_PICKUP')
              AND o.pickupHoldExpiresAt IS NOT NULL
              AND o.pickupHoldExpiresAt < :now
            ORDER BY o.id ASC
            """)
    List<Order> findExpiredClickAndCollectOrders(@Param("now") Instant now);
}
