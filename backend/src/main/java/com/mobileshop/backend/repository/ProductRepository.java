package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long> {

    @Query("SELECT p FROM Product p JOIN FETCH p.category JOIN FETCH p.brand WHERE p.id IN :ids")
    List<Product> findByIdInWithCategoryAndBrand(@Param("ids") Collection<Long> ids);

    @Query("SELECT p FROM Product p JOIN FETCH p.category JOIN FETCH p.brand WHERE p.isActive = true ORDER BY p.id ASC")
    List<Product> findAllActiveWithCategoryAndBrand();

    @Query("SELECT p FROM Product p JOIN FETCH p.category JOIN FETCH p.brand ORDER BY p.id DESC")
    List<Product> findAllWithCategoryAndBrand();

    @Query("SELECT p FROM Product p JOIN FETCH p.category JOIN FETCH p.brand WHERE p.id = :id AND p.isActive = true")
    Optional<Product> findActiveByIdWithCategoryAndBrand(@Param("id") Long id);

    @Query("SELECT p FROM Product p JOIN FETCH p.category JOIN FETCH p.brand WHERE p.id = :id")
    Optional<Product> findByIdWithCategoryAndBrand(@Param("id") Long id);

    @Query("SELECT p FROM Product p JOIN FETCH p.category JOIN FETCH p.brand WHERE p.slug = :slug AND p.isActive = true")
    Optional<Product> findActiveBySlugWithCategoryAndBrand(@Param("slug") String slug);

    boolean existsBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, Long id);

    long countByCategory_Id(Long categoryId);

    long countByBrand_Id(Long brandId);

    @Query(value = """
            SELECT adc.accessory_product_id, dm.model_name
            FROM accessory_device_compatibilities adc
            JOIN device_models dm ON dm.id = adc.device_model_id
            WHERE dm.is_active = TRUE
            ORDER BY dm.release_year DESC NULLS LAST, dm.model_name ASC
            """, nativeQuery = true)
    List<Object[]> findAllCompatibleDeviceMappings();

    @Query(value = """
            SELECT adc.accessory_product_id, dm.model_name
            FROM accessory_device_compatibilities adc
            JOIN device_models dm ON dm.id = adc.device_model_id
            WHERE dm.is_active = TRUE AND adc.accessory_product_id = :productId
            ORDER BY dm.release_year DESC NULLS LAST, dm.model_name ASC
            """, nativeQuery = true)
    List<Object[]> findCompatibleDeviceMappingsByProductId(@Param("productId") Long productId);

    @Query(value = """
            SELECT r.id,
                   r.product_id,
                   sku.name AS sku_name,
                   r.user_id,
                   u.full_name,
                   r.rating,
                   r.content,
                   r.is_verified_purchase,
                   TO_CHAR(r.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh', 'YYYY-MM-DD') AS created_date
            FROM product_reviews r
            JOIN product_skus sku ON sku.id = r.sku_id
            JOIN users u ON u.id = r.user_id
            WHERE r.product_id = :productId
              AND r.moderation_status = 'APPROVED'
            ORDER BY r.created_at DESC
            """, nativeQuery = true)
    List<Object[]> findApprovedReviewsByProductId(@Param("productId") Long productId);
}
