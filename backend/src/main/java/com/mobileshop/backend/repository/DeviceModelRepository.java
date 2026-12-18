package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.DeviceModel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DeviceModelRepository extends JpaRepository<DeviceModel, Long> {

    @Query("SELECT dm FROM DeviceModel dm JOIN FETCH dm.brand WHERE dm.isActive = true ORDER BY dm.brand.displayOrder ASC, dm.releaseYear DESC NULLS LAST, dm.modelName ASC")
    List<DeviceModel> findAllActiveWithBrand();

    @Query("SELECT dm FROM DeviceModel dm JOIN FETCH dm.brand ORDER BY dm.brand.displayOrder ASC, dm.releaseYear DESC NULLS LAST, dm.modelName ASC")
    List<DeviceModel> findAllWithBrand();

    Optional<DeviceModel> findBySlugIgnoreCase(String slug);

    boolean existsBySlugIgnoreCase(String slug);
}
