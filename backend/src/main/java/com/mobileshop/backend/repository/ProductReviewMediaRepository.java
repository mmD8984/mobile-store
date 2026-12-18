package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.ProductReviewMedia;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface ProductReviewMediaRepository extends JpaRepository<ProductReviewMedia, Long> {
    List<ProductReviewMedia> findByReviewIdOrderByDisplayOrderAscIdAsc(Long reviewId);
    List<ProductReviewMedia> findByReviewIdInOrderByDisplayOrderAscIdAsc(Collection<Long> reviewIds);

    @Modifying
    @Query("DELETE FROM ProductReviewMedia m WHERE m.reviewId = :reviewId")
    void deleteByReviewId(@Param("reviewId") Long reviewId);
}
