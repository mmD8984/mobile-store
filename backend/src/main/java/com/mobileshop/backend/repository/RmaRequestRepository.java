package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.RmaRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RmaRequestRepository extends JpaRepository<RmaRequest, Long> {

    @Query("""
            SELECT r FROM RmaRequest r
            JOIN FETCH r.store
            JOIN FETCH r.returnedSku rs
            JOIN FETCH rs.product
            LEFT JOIN FETCH r.returnedSerial
            LEFT JOIN FETCH r.replacementSku rps
            LEFT JOIN FETCH rps.product
            LEFT JOIN FETCH r.replacementSerial
            ORDER BY r.createdAt DESC, r.id DESC
            """)
    List<RmaRequest> findAllDetailed();

    @Query("""
            SELECT r FROM RmaRequest r
            JOIN FETCH r.store
            JOIN FETCH r.returnedSku rs
            JOIN FETCH rs.product
            LEFT JOIN FETCH r.returnedSerial
            LEFT JOIN FETCH r.replacementSku rps
            LEFT JOIN FETCH rps.product
            LEFT JOIN FETCH r.replacementSerial
            WHERE r.store.id = :storeId
            ORDER BY r.createdAt DESC, r.id DESC
            """)
    List<RmaRequest> findByStoreIdDetailed(@Param("storeId") Long storeId);

    @Query("""
            SELECT r FROM RmaRequest r
            JOIN FETCH r.store
            JOIN FETCH r.returnedSku rs
            JOIN FETCH rs.product
            LEFT JOIN FETCH r.returnedSerial
            LEFT JOIN FETCH r.replacementSku rps
            LEFT JOIN FETCH rps.product
            LEFT JOIN FETCH r.replacementSerial
            WHERE r.id = :id
            """)
    Optional<RmaRequest> findByIdDetailed(@Param("id") Long id);

    List<RmaRequest> findByOrderIdOrderByCreatedAtDesc(Long orderId);
}
