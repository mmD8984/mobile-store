package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.Supplier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    List<Supplier> findAllByOrderByIdAsc();

    List<Supplier> findByIsActiveTrueOrderByIdAsc();

    boolean existsByCodeIgnoreCase(String code);
}
