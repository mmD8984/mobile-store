package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.AccessoryDeviceCompatibility;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface AccessoryDeviceCompatibilityRepository extends JpaRepository<AccessoryDeviceCompatibility, Long> {

    @Query("SELECT adc FROM AccessoryDeviceCompatibility adc JOIN FETCH adc.deviceModel dm JOIN FETCH dm.brand WHERE adc.accessoryProductId = :productId ORDER BY dm.releaseYear DESC NULLS LAST, dm.modelName ASC")
    List<AccessoryDeviceCompatibility> findByAccessoryProductIdWithDeviceModel(@Param("productId") Long productId);

    @Query("SELECT adc FROM AccessoryDeviceCompatibility adc JOIN FETCH adc.deviceModel dm WHERE dm.isActive = true AND adc.accessoryProductId IN :productIds ORDER BY dm.releaseYear DESC NULLS LAST, dm.modelName ASC")
    List<AccessoryDeviceCompatibility> findActiveByAccessoryProductIdIn(@Param("productIds") Collection<Long> productIds);

    @Modifying
    @Query("DELETE FROM AccessoryDeviceCompatibility adc WHERE adc.accessoryProductId = :productId")
    void deleteByAccessoryProductId(@Param("productId") Long productId);
}
