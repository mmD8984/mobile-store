package com.mobileshop.backend.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StoreAvailabilityResponse {
    private Long id;
    private String code;
    private String name;
    private String address;
    private String province;
    private String district;
    private String ward;
    private String hotline;
    private String openTime;
    private String closeTime;
    private Double latitude;
    private Double longitude;
    private Boolean isMainStore;
    private Boolean canFulfillOnline;
    private Boolean canClickAndCollect;
    private Boolean isActive;

    private Double distanceKm;
    private Long skuId;
    private Integer physicalQuantity;
    private Integer reservedQuantity;
    private Integer availableQuantity;
    private Boolean isInStockForRequestedQty;
}
