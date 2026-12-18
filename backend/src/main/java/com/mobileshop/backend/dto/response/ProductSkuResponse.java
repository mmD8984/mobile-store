package com.mobileshop.backend.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductSkuResponse {
    private Long id;
    private Long productId;
    private String skuCode;
    private String barcode;
    private String name;
    private Map<String, Object> variantAttributes;
    private Map<String, Object> techSpecs;
    private BigDecimal listPrice;
    private BigDecimal salePrice;
    private Integer weightGrams;
    private String thumbnailUrl;
    private Boolean isActive;
    private Long availableQuantity;
    private Long flashSaleItemId;
    private BigDecimal flashSalePrice;
    private Integer flashSaleQuota;
    private Integer flashSaleSold;
    private String flashSaleEndAt;
}
