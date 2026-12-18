package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.ProductImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {

    List<ProductImage> findByProductIdOrderByIsPrimaryDescDisplayOrderAscIdAsc(Long productId);

    List<ProductImage> findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(Collection<Long> productIds);

    void deleteByProductId(Long productId);
}
