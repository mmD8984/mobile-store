package com.mobileshop.backend.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StoreInventoryResponse {
    private Long id;
    private Long storeId;
    private String storeCode;
    private String storeName;
    private Long skuId;
    private String skuCode;
    private String skuName;
    private String productType;
    private Integer quantity;
    private Integer reservedQuantity;
    private Integer transferHoldQuantity;
    private Integer availableQuantity;
    private Integer lowStockThreshold;
}
