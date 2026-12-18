package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.GoodsReceipt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface GoodsReceiptRepository extends JpaRepository<GoodsReceipt, Long> {

    @Query("""
            SELECT gr FROM GoodsReceipt gr
            JOIN FETCH gr.supplier sup
            JOIN FETCH gr.store st
            WHERE (:storeId IS NULL OR st.id = :storeId)
            ORDER BY gr.createdAt DESC
            """)
    List<GoodsReceipt> findByOptionalStoreId(@Param("storeId") Long storeId);

    @Query("""
            SELECT gr FROM GoodsReceipt gr
            JOIN FETCH gr.supplier sup
            JOIN FETCH gr.store st
            WHERE gr.id = :id
            """)
    Optional<GoodsReceipt> findByIdWithDetails(@Param("id") Long id);
}
