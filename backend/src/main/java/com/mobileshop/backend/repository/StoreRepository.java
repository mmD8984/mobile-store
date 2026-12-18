package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.Store;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface StoreRepository extends JpaRepository<Store, Long> {

    List<Store> findByIsActiveTrueOrderByIsMainStoreDescIdAsc();

    List<Store> findAllByOrderByIsMainStoreDescIdAsc();

    Optional<Store> findByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, Long id);

    @Query(value = """
            SELECT s.*, fn_haversine_distance_km(:lat, :lng, s.latitude, s.longitude) AS distance_km
            FROM stores s
            WHERE s.is_active = TRUE AND s.can_fulfill_online = TRUE
            ORDER BY distance_km ASC, s.is_main_store DESC, s.id ASC
            """, nativeQuery = true)
    List<Store> findActiveOnlineStoresOrderedByDistance(
            @Param("lat") double lat,
            @Param("lng") double lng
    );

    @Query(value = """
            SELECT fn_haversine_distance_km(:lat1, :lng1, :lat2, :lng2)
            """, nativeQuery = true)
    Double calculateDistanceKm(
            @Param("lat1") double lat1,
            @Param("lng1") double lng1,
            @Param("lat2") double lat2,
            @Param("lng2") double lng2
    );

    @Query(value = """
            SELECT s.id,
                   s.code,
                   s.name,
                   s.address,
                   s.province,
                   s.district,
                   s.ward,
                   s.hotline,
                   TO_CHAR(s.open_time, 'HH24:MI') AS open_time,
                   TO_CHAR(s.close_time, 'HH24:MI') AS close_time,
                   s.latitude,
                   s.longitude,
                   s.is_main_store,
                   s.can_fulfill_online,
                   s.can_click_and_collect,
                   s.is_active,
                   fn_haversine_distance_km(:lat, :lng, s.latitude, s.longitude) AS distance_km,
                   COALESCE(si.quantity, 0) AS physical_quantity,
                   COALESCE(si.reserved_quantity, 0) AS reserved_quantity,
                   COALESCE(si.available_quantity, 0) AS available_quantity
            FROM stores s
            LEFT JOIN store_inventories si ON si.store_id = s.id AND si.sku_id = :skuId
            WHERE s.is_active = TRUE
            ORDER BY distance_km ASC, s.id ASC
            """, nativeQuery = true)
    List<Object[]> findNearestStoresWithStockForSku(
            @Param("lat") double lat,
            @Param("lng") double lng,
            @Param("skuId") long skuId
    );

    @Query(value = """
            SELECT s.id,
                   s.code,
                   s.name,
                   s.address,
                   s.province,
                   s.district,
                   s.ward,
                   s.hotline,
                   TO_CHAR(s.open_time, 'HH24:MI') AS open_time,
                   TO_CHAR(s.close_time, 'HH24:MI') AS close_time,
                   s.latitude,
                   s.longitude,
                   s.is_main_store,
                   s.can_fulfill_online,
                   s.can_click_and_collect,
                   s.is_active,
                   fn_haversine_distance_km(:lat, :lng, s.latitude, s.longitude) AS distance_km,
                   COALESCE(SUM(si.quantity), 0) AS physical_quantity,
                   COALESCE(SUM(si.reserved_quantity), 0) AS reserved_quantity,
                   COALESCE(SUM(si.available_quantity), 0) AS available_quantity
            FROM stores s
            LEFT JOIN store_inventories si ON si.store_id = s.id
            WHERE s.is_active = TRUE
            GROUP BY s.id
            ORDER BY distance_km ASC, s.id ASC
            """, nativeQuery = true)
    List<Object[]> findNearestStoresWithTotalStock(
            @Param("lat") double lat,
            @Param("lng") double lng
    );
}
