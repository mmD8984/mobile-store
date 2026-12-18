package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.CartItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    @Query("""
            SELECT ci FROM CartItem ci
            JOIN FETCH ci.sku s
            JOIN FETCH s.product p
            JOIN FETCH p.brand b
            WHERE ci.cartId = :cartId
            ORDER BY ci.id ASC
            """)
    List<CartItem> findAllByCartIdWithSkuAndProduct(@Param("cartId") Long cartId);

    @Query("""
            SELECT ci FROM CartItem ci
            JOIN FETCH ci.sku s
            JOIN FETCH s.product p
            WHERE ci.cartId = :cartId AND s.id = :skuId AND ci.crossSellComboId IS NULL
            """)
    Optional<CartItem> findByCartIdAndSkuIdWithoutCombo(@Param("cartId") Long cartId, @Param("skuId") Long skuId);

    @Query("""
            SELECT ci FROM CartItem ci
            JOIN FETCH ci.sku s
            JOIN FETCH s.product p
            WHERE ci.cartId = :cartId AND s.id = :skuId AND ci.crossSellComboId = :comboId
            """)
    Optional<CartItem> findByCartIdAndSkuIdWithCombo(
            @Param("cartId") Long cartId,
            @Param("skuId") Long skuId,
            @Param("comboId") Long comboId
    );

    @Query("""
            SELECT ci FROM CartItem ci
            JOIN FETCH ci.sku s
            JOIN FETCH s.product p
            WHERE ci.id = :itemId AND ci.cartId = :cartId
            """)
    Optional<CartItem> findByIdAndCartId(@Param("itemId") Long itemId, @Param("cartId") Long cartId);

    void deleteByCartId(Long cartId);

    @Modifying
    @Query("DELETE FROM CartItem ci WHERE ci.cartId = :cartId AND ci.sku.id IN :skuIds")
    int deleteByCartIdAndSkuIds(@Param("cartId") Long cartId, @Param("skuIds") Collection<Long> skuIds);
}
