package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.dto.response.StoreAvailabilityResponse;
import com.mobileshop.backend.dto.response.StoreInventoryResponse;
import com.mobileshop.backend.dto.response.StoreResponse;
import com.mobileshop.backend.service.StoreService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(
    name = "CN 20, 27, 28 - Hệ thống Cửa hàng, Định vị Haversine & Tồn kho 2 lớp",
    description = "Tra cứu showroom, tính khoảng cách Haversine kết hợp tồn kho khả dụng theo SKU và bảng tồn kho chi tiết"
)
public class StoreController {

    private final StoreService storeService;

    @GetMapping("/stores")
    @Operation(summary = "1. Lấy danh sách toàn bộ cửa hàng / showroom đang hoạt động")
    public ResponseEntity<ApiResponse<List<StoreResponse>>> getAllStores() {
        List<StoreResponse> stores = storeService.getAllActiveStores();
        return ResponseEntity.ok(ApiResponse.<List<StoreResponse>>builder()
                .status(200)
                .message("Lấy danh sách cửa hàng thành công.")
                .data(stores)
                .build());
    }

    @GetMapping("/stores/nearest-available")
    @Operation(summary = "2. Tìm cửa hàng gần nhất theo GPS (Haversine SQL) kèm tồn kho khả dụng")
    public ResponseEntity<ApiResponse<List<StoreAvailabilityResponse>>> findNearestStores(
            @RequestParam(defaultValue = "10.774596") double lat,
            @RequestParam(defaultValue = "106.703556") double lng,
            @RequestParam(required = false) Long skuId,
            @RequestParam(defaultValue = "1") int qty
    ) {
        List<StoreAvailabilityResponse> results = storeService.findNearestStoresWithStock(lat, lng, skuId, qty);
        return ResponseEntity.ok(ApiResponse.<List<StoreAvailabilityResponse>>builder()
                .status(200)
                .message("Lấy danh sách cửa hàng gần nhất thành công.")
                .data(results)
                .build());
    }

    @GetMapping("/inventories")
    @Operation(summary = "3. Lấy bảng tồn kho 2 lớp chi tiết theo cửa hàng (hoặc toàn chuỗi)")
    public ResponseEntity<ApiResponse<List<StoreInventoryResponse>>> getInventories(
            @RequestParam(required = false) Long storeId
    ) {
        List<StoreInventoryResponse> inventories = storeService.getInventories(storeId);
        return ResponseEntity.ok(ApiResponse.<List<StoreInventoryResponse>>builder()
                .status(200)
                .message("Lấy dữ liệu tồn kho thành công.")
                .data(inventories)
                .build());
    }
}
