package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.StoreInventory;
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
public interface StoreInventoryRepository extends JpaRepository<StoreInventory, Long> {

    Optional<StoreInventory> findByStore_IdAndSku_Id(Long storeId, Long skuId);

    @Query("""
            SELECT si FROM StoreInventory si
            JOIN FETCH si.store st
            JOIN FETCH si.sku sk
            JOIN FETCH sk.product p
            WHERE st.isActive = true AND sk.isActive = true
            ORDER BY st.id ASC, sk.id ASC
            """)
    List<StoreInventory> findAllActive();

    @Query("""
            SELECT si FROM StoreInventory si
            JOIN FETCH si.store st
            JOIN FETCH si.sku sk
            JOIN FETCH sk.product p
            WHERE st.isActive = true AND sk.isActive = true AND st.id = :storeId
            ORDER BY sk.id ASC
            """)
    List<StoreInventory> findAllActiveByStoreId(@Param("storeId") Long storeId);

    @Query("""
            SELECT si FROM StoreInventory si
            JOIN FETCH si.store st
            JOIN FETCH si.sku sk
            JOIN FETCH sk.product p
            JOIN FETCH p.category c
            JOIN FETCH p.brand b
            WHERE (:storeId IS NULL OR st.id = :storeId)
            ORDER BY st.id ASC, sk.id ASC
            """)
    List<StoreInventory> findDetailedByOptionalStoreId(@Param("storeId") Long storeId);

    @Query("""
            SELECT si FROM StoreInventory si
            JOIN FETCH si.store st
            JOIN FETCH si.sku sk
            WHERE sk.id IN :skuIds AND st.isActive = true
            """)
    List<StoreInventory> findBySkuIdInAndActiveStores(@Param("skuIds") Collection<Long> skuIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT si FROM StoreInventory si
            JOIN FETCH si.store st
            JOIN FETCH si.sku sk
            WHERE st.id = :storeId AND sk.id = :skuId
            """)
    Optional<StoreInventory> findByStoreIdAndSkuIdForUpdate(
            @Param("storeId") Long storeId,
            @Param("skuId") Long skuId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT si FROM StoreInventory si
            JOIN FETCH si.store st
            JOIN FETCH si.sku sk
            WHERE st.id = :storeId AND sk.id IN :skuIds
            ORDER BY sk.id ASC
            """)
    List<StoreInventory> findByStoreIdAndSkuIdInForUpdate(
            @Param("storeId") Long storeId,
            @Param("skuIds") Collection<Long> skuIds
    );

    @Query("""
            SELECT sk.product.id, SUM(si.availableQuantity)
            FROM StoreInventory si
            JOIN si.sku sk
            JOIN si.store st
            WHERE st.isActive = true AND sk.isActive = true
            GROUP BY sk.product.id
            """)
    List<Object[]> sumAvailableQuantityGroupByProductId();

    @Query("""
            SELECT COALESCE(SUM(si.availableQuantity), 0)
            FROM StoreInventory si
            JOIN si.sku sk
            JOIN si.store st
            WHERE st.isActive = true AND sk.isActive = true AND sk.product.id = :productId
            """)
    Long sumAvailableQuantityByProductId(@Param("productId") Long productId);

    @Query("""
            SELECT COALESCE(SUM(si.availableQuantity), 0)
            FROM StoreInventory si
            JOIN si.sku sk
            JOIN si.store st
            WHERE st.isActive = true AND sk.isActive = true AND sk.id = :skuId
            """)
    Long sumAvailableQuantityBySkuId(@Param("skuId") Long skuId);

    @Query("""
            SELECT sk.id, COALESCE(SUM(si.availableQuantity), 0)
            FROM StoreInventory si
            JOIN si.sku sk
            JOIN si.store st
            WHERE st.isActive = true AND sk.isActive = true AND sk.id IN :skuIds
            GROUP BY sk.id
            """)
    List<Object[]> sumAvailableQuantityGroupBySkuId(@Param("skuIds") Collection<Long> skuIds);
}
