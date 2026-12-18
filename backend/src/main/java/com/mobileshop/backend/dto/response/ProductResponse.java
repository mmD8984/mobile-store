package com.mobileshop.backend.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductResponse {
    private Long id;
    private Long categoryId;
    private String categoryName;
    private String categorySlug;
    private Long brandId;
    private String brandName;
    private String brandSlug;
    private String name;
    private String slug;
    private String productType;
    private Boolean requiresSerial;
    private Short warrantyMonths;
    private BigDecimal vatRate;
    private String shortDescription;
    private List<String> highlights;
    private String description;
    private String thumbnailUrl;
    private String sourceUrl;
    private Map<String, Object> specifications;
    private BigDecimal minPrice;
    private BigDecimal maxPrice;
    private BigDecimal ratingAvg;
    private Integer ratingCount;
    private Boolean isActive;
    private Long totalAvailableStock;
    private List<ProductSkuResponse> skus;
    private List<ProductImageDto> images;
    private List<String> compatibleDeviceNames;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProductImageDto {
        private Long id;
        private Long productId;
        private Long skuId;
        private String imageUrl;
        private String altText;
        private String colorLabel;
        private String sourcePageUrl;
        private Short displayOrder;
        private Boolean isPrimary;
    }
}
