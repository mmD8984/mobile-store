package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.StockTransfer;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface StockTransferRepository extends JpaRepository<StockTransfer, Long> {

    @Query("""
            SELECT st FROM StockTransfer st
            JOIN FETCH st.fromStore
            JOIN FETCH st.toStore
            ORDER BY st.createdAt DESC, st.id DESC
            """)
    List<StockTransfer> findAllWithStores();

    @Query("""
            SELECT st FROM StockTransfer st
            JOIN FETCH st.fromStore
            JOIN FETCH st.toStore
            WHERE st.fromStore.id = :storeId OR st.toStore.id = :storeId
            ORDER BY st.createdAt DESC, st.id DESC
            """)
    List<StockTransfer> findByStoreInvolved(@Param("storeId") Long storeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT st FROM StockTransfer st
            JOIN FETCH st.fromStore
            JOIN FETCH st.toStore
            WHERE st.id = :id
            """)
    Optional<StockTransfer> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT st FROM StockTransfer st
            JOIN FETCH st.fromStore
            JOIN FETCH st.toStore
            WHERE st.id = :id
            """)
    Optional<StockTransfer> findByIdWithStores(@Param("id") Long id);
}
