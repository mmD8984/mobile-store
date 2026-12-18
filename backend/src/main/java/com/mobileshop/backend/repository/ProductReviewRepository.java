package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.ProductReview;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProductReviewRepository extends JpaRepository<ProductReview, Long> {

    boolean existsByUser_IdAndOrderItemId(Long userId, Long orderItemId);

    Optional<ProductReview> findByUser_IdAndOrderItemId(Long userId, Long orderItemId);

    @Query("""
            SELECT r FROM ProductReview r
            JOIN FETCH r.sku s
            JOIN FETCH s.product p
            JOIN FETCH r.user u
            WHERE r.productId = :productId
              AND r.moderationStatus = 'APPROVED'
            ORDER BY r.createdAt DESC, r.id DESC
            """)
    List<ProductReview> findApprovedByProductId(@Param("productId") Long productId);

    @Query("""
            SELECT r FROM ProductReview r
            JOIN FETCH r.sku s
            JOIN FETCH s.product p
            JOIN FETCH r.user u
            WHERE r.user.id = :userId
            ORDER BY r.createdAt DESC, r.id DESC
            """)
    List<ProductReview> findByUserIdWithDetails(@Param("userId") Long userId);

    @Query("""
            SELECT r FROM ProductReview r
            JOIN FETCH r.sku s
            JOIN FETCH s.product p
            JOIN FETCH r.user u
            ORDER BY r.reportedCount DESC, r.createdAt DESC, r.id DESC
            """)
    List<ProductReview> findAllForAdminModeration();

    @Query("""
            SELECT r FROM ProductReview r
            JOIN FETCH r.sku s
            JOIN FETCH s.product p
            JOIN FETCH r.user u
            WHERE r.id = :id
            """)
    Optional<ProductReview> findByIdWithDetails(@Param("id") Long id);
}
