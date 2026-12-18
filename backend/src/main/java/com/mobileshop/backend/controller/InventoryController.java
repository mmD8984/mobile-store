package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.InventoryAndReceiptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "CN 20 & CN 37 - Bảng Tồn kho 2 Lớp, Lịch sử Biến động & Điều chỉnh Kiểm kê",
    description = "Theo dõi tồn kho 2 lớp (quantity, reserved_quantity, available_quantity) phân quyền chặt theo store_id cho STAFF"
)
public class InventoryController {

    private final InventoryAndReceiptService service;

    @GetMapping("/stocks")
    @Operation(summary = "1. Xem bảng tồn kho 2 lớp chi tiết (STAFF chỉ được xem store_id phụ trách; ADMIN xem toàn chuỗi)")
    public ResponseEntity<ApiResponse<List<InventoryAndReceiptService.DetailedInventoryRowDto>>> getStocks(
            @AuthenticationPrincipal User currentUser,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) String categorySlug,
            @RequestParam(required = false) String productType,
            @RequestParam(required = false) String stockStatus,
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(ApiResponse.<List<InventoryAndReceiptService.DetailedInventoryRowDto>>builder()
                .status(200)
                .message("Lấy bảng tồn kho 2 lớp thành công.")
                .data(service.getScopedInventories(currentUser, storeId, categorySlug, productType, stockStatus, keyword))
                .build());
    }

    @GetMapping("/serials")
    @Operation(summary = "2. Xem danh sách mã IMEI đang IN_STOCK của 1 SKU tại cửa hàng")
    public ResponseEntity<ApiResponse<List<String>>> getInStockSerials(
            @AuthenticationPrincipal User currentUser,
            @RequestParam(required = false) Long storeId,
            @RequestParam Long skuId
    ) {
        return ResponseEntity.ok(ApiResponse.<List<String>>builder()
                .status(200)
                .message("Lấy danh sách mã IMEI sẵn có trong kho thành công.")
                .data(service.getAvailableImeisInStore(currentUser, storeId, skuId))
                .build());
    }

    @GetMapping("/transactions")
    @Operation(summary = "3. Xem sổ cái lịch sử biến động tồn kho (bán hàng, giữ chỗ, hoàn kho, nhập kho, kiểm kê)")
    public ResponseEntity<ApiResponse<List<InventoryAndReceiptService.InventoryTransactionDto>>> getTransactions(
            @AuthenticationPrincipal User currentUser,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long skuId,
            @RequestParam(required = false) String transactionType
    ) {
        return ResponseEntity.ok(ApiResponse.<List<InventoryAndReceiptService.InventoryTransactionDto>>builder()
                .status(200)
                .message("Lấy lịch sử biến động tồn kho thành công.")
                .data(service.getInventoryLedger(currentUser, storeId, skuId, transactionType))
                .build());
    }

    @PostMapping("/stocktake-adjust")
    @Operation(summary = "4. Điều chỉnh kiểm kê tăng/giảm tồn kho thực tế (ràng buộc newQuantity >= reservedQuantity)")
    public ResponseEntity<ApiResponse<InventoryAndReceiptService.DetailedInventoryRowDto>> adjustStocktake(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody InventoryAndReceiptService.StocktakeAdjustRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<InventoryAndReceiptService.DetailedInventoryRowDto>builder()
                .status(200)
                .message("Đã ghi nhận biên bản điều chỉnh kiểm kê tồn kho thành công.")
                .data(service.adjustStocktake(currentUser, request))
                .build());
    }
}
