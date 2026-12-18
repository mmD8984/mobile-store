package com.mobileshop.backend.service;

import com.mobileshop.backend.dto.response.StoreAvailabilityResponse;
import com.mobileshop.backend.dto.response.StoreInventoryResponse;
import com.mobileshop.backend.dto.response.StoreResponse;
import com.mobileshop.backend.entity.Store;
import com.mobileshop.backend.entity.StoreInventory;
import com.mobileshop.backend.repository.StoreInventoryRepository;
import com.mobileshop.backend.repository.StoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StoreService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final StoreRepository storeRepository;
    private final StoreInventoryRepository storeInventoryRepository;
    private final GeocodingService geocodingService;

    public List<StoreResponse> getAllActiveStores() {
        return storeRepository.findByIsActiveTrueOrderByIsMainStoreDescIdAsc()
                .stream()
                .map(this::toStoreResponse)
                .toList();
    }

    public List<StoreAvailabilityResponse> findNearestStoresWithStock(
            double lat,
            double lng,
            Long skuId,
            int requestedQty
    ) {
        geocodingService.validateCoordinates(lat, lng);
        int safeQty = Math.max(1, requestedQty);
        List<Object[]> rows = skuId != null
                ? storeRepository.findNearestStoresWithStockForSku(lat, lng, skuId)
                : storeRepository.findNearestStoresWithTotalStock(lat, lng);

        return rows.stream().map(row -> {
            double rawDistance = row[16] != null ? ((Number) row[16]).doubleValue() : 0.0;
            double roundedDistance = Math.round(rawDistance * 100.0) / 100.0;
            int physicalQty = row[17] != null ? ((Number) row[17]).intValue() : 0;
            int reservedQty = row[18] != null ? ((Number) row[18]).intValue() : 0;
            int availableQty = row[19] != null ? ((Number) row[19]).intValue() : 0;

            return StoreAvailabilityResponse.builder()
                    .id(((Number) row[0]).longValue())
                    .code((String) row[1])
                    .name((String) row[2])
                    .address((String) row[3])
                    .province((String) row[4])
                    .district((String) row[5])
                    .ward((String) row[6])
                    .hotline((String) row[7])
                    .openTime((String) row[8])
                    .closeTime((String) row[9])
                    .latitude(((Number) row[10]).doubleValue())
                    .longitude(((Number) row[11]).doubleValue())
                    .isMainStore((Boolean) row[12])
                    .canFulfillOnline((Boolean) row[13])
                    .canClickAndCollect((Boolean) row[14])
                    .isActive((Boolean) row[15])
                    .distanceKm(roundedDistance)
                    .skuId(skuId)
                    .physicalQuantity(physicalQty)
                    .reservedQuantity(reservedQty)
                    .availableQuantity(availableQty)
                    .isInStockForRequestedQty(skuId != null ? availableQty >= safeQty : availableQty > 0)
                    .build();
        }).toList();
    }

    public List<StoreInventoryResponse> getInventories(Long storeId) {
        List<StoreInventory> list = storeId != null
                ? storeInventoryRepository.findAllActiveByStoreId(storeId)
                : storeInventoryRepository.findAllActive();

        return list.stream().map(si -> StoreInventoryResponse.builder()
                .id(si.getId())
                .storeId(si.getStore().getId())
                .storeCode(si.getStore().getCode())
                .storeName(si.getStore().getName())
                .skuId(si.getSku().getId())
                .skuCode(si.getSku().getSkuCode())
                .skuName(si.getSku().getName())
                .productType(si.getSku().getProduct().getProductType())
                .quantity(si.getQuantity())
                .reservedQuantity(si.getReservedQuantity())
                .transferHoldQuantity(si.getTransferHoldQuantity())
                .availableQuantity(si.getAvailableQuantity())
                .lowStockThreshold(si.getLowStockThreshold())
                .build()).toList();
    }

    public StoreResponse toStoreResponse(Store s) {
        return mapStoreToResponse(s);
    }

    public static StoreResponse mapStoreToResponse(Store s) {
        return StoreResponse.builder()
                .id(s.getId())
                .code(s.getCode())
                .name(s.getName())
                .address(s.getAddress())
                .province(s.getProvince())
                .district(s.getDistrict())
                .ward(s.getWard())
                .hotline(s.getHotline())
                .email(s.getEmail())
                .openTime(s.getOpenTime() != null ? s.getOpenTime().format(TIME_FMT) : "08:00")
                .closeTime(s.getCloseTime() != null ? s.getCloseTime().format(TIME_FMT) : "21:30")
                .latitude(s.getLatitude())
                .longitude(s.getLongitude())
                .imageUrl(s.getImageUrl())
                .isMainStore(s.getIsMainStore())
                .canFulfillOnline(s.getCanFulfillOnline())
                .canClickAndCollect(s.getCanClickAndCollect())
                .isActive(s.getIsActive())
                .build();
    }
}
