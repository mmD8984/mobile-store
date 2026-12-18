package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.ProductSku;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProductSkuRepository extends JpaRepository<ProductSku, Long> {

    List<ProductSku> findByProductIdInAndIsActiveTrueOrderBySalePriceAscIdAsc(Collection<Long> productIds);

    List<ProductSku> findByProductIdInOrderBySalePriceAscIdAsc(Collection<Long> productIds);

    List<ProductSku> findByProductIdAndIsActiveTrueOrderBySalePriceAscIdAsc(Long productId);

    List<ProductSku> findByProductIdOrderBySalePriceAscIdAsc(Long productId);

    @Query("SELECT s FROM ProductSku s JOIN FETCH s.product p WHERE s.id = :id")
    Optional<ProductSku> findByIdWithProduct(@Param("id") Long id);

    @Query("SELECT s FROM ProductSku s JOIN FETCH s.product p WHERE s.id IN :ids")
    List<ProductSku> findByIdInWithProduct(@Param("ids") Collection<Long> ids);

    @Query("SELECT s FROM ProductSku s JOIN FETCH s.product p WHERE LOWER(s.skuCode) = LOWER(:code) OR s.barcode = :code")
    Optional<ProductSku> findBySkuCodeOrBarcodeWithProduct(@Param("code") String code);

    boolean existsBySkuCodeIgnoreCase(String skuCode);

    boolean existsBySkuCodeIgnoreCaseAndIdNot(String skuCode, Long id);

    boolean existsByBarcode(String barcode);

    boolean existsByBarcodeAndIdNot(String barcode, Long id);
}
