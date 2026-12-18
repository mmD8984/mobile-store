package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.OrderService;
import com.mobileshop.backend.service.PosService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/pos")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "CN 19 - Bán lẻ Trực tiếp Tại Quầy (Mobile POS - Ngoại lệ Trừ thẳng Tồn & Quét N IMEI)",
    description = "API bán hàng tại quầy POS: khóa phạm vi store_id, quét barcode/IMEI, trừ thẳng quantity giữ nguyên reserved_quantity"
)
public class PosController {

    private final PosService posService;

    @GetMapping("/catalog")
    @Operation(summary = "1. Tra cứu SKU đang còn sẵn hàng khả dụng tại quầy POS (tìm theo tên, mã SKU hoặc barcode)")
    public ResponseEntity<ApiResponse<List<PosService.PosCatalogSkuDto>>> getPosCatalog(
            @AuthenticationPrincipal User currentUser,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(ApiResponse.<List<PosService.PosCatalogSkuDto>>builder()
                .status(200)
                .message("Lấy danh sách sản phẩm khả dụng tại quầy POS thành công.")
                .data(posService.getPosCatalog(currentUser, storeId, keyword))
                .build());
    }

    @GetMapping("/customer-lookup")
    @Operation(summary = "2. Định danh khách hàng thành viên tại quầy theo Số điện thoại hoặc Email Google")
    public ResponseEntity<ApiResponse<PosService.PosCustomerLookupDto>> lookupCustomer(
            @AuthenticationPrincipal User currentUser,
            @RequestParam String identifier
    ) {
        return ResponseEntity.ok(ApiResponse.<PosService.PosCustomerLookupDto>builder()
                .status(200)
                .message("Tra cứu thông tin khách hàng thành công.")
                .data(posService.lookupCustomerAtCounter(currentUser, identifier).orElse(null))
                .build());
    }

    @GetMapping("/validate-imei")
    @Operation(summary = "3. Kiểm tra nhanh tính hợp lệ của mã IMEI khi dùng súng quét mã vạch tại quầy POS")
    public ResponseEntity<ApiResponse<Map<String, Object>>> validateImei(
            @AuthenticationPrincipal User currentUser,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long skuId,
            @RequestParam String imei
    ) {
        return ResponseEntity.ok(ApiResponse.<Map<String, Object>>builder()
                .status(200)
                .message("Mã IMEI hợp lệ và sẵn sàng xuất bán tại quầy.")
                .data(posService.validatePosImei(currentUser, storeId, skuId, imei))
                .build());
    }

    @PostMapping("/orders")
    @Operation(summary = "4. Khởi tạo đơn POS (CASH hoàn tất ngay; VIETQR mở phiên chờ Webhook SePay tự động 15 phút)")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> createPosOrder(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody PosService.CreatePosOrderRequest request
    ) {
        OrderService.OrderDetailDto created = posService.createPosOrder(currentUser, request);
        String msg = "PAID".equals(created.getPaymentStatus())
                ? "Hoàn tất đơn bán lẻ tại quầy POS (" + created.getOrderCode() + ") thành công!"
                : "Đã tạo phiên thanh toán VietQR tại quầy POS (" + created.getOrderCode() + "). Đang chờ xác nhận chuyển khoản tự động...";
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(201)
                .message(msg)
                .data(created)
                .build());
    }

    @GetMapping("/orders/{orderId}")
    @Operation(summary = "5. Tra cứu trạng thái đơn hàng POS (phục vụ màn hình chờ khách quét VietQR tự động)")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> getPosOrderDetail(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(200)
                .message("Lấy thông tin đơn hàng POS thành công.")
                .data(posService.getPosOrderDetail(currentUser, orderId))
                .build());
    }

    @PostMapping("/orders/{orderId}/cancel")
    @Operation(summary = "6. Hủy phiên chờ quét mã VietQR tại quầy POS (giải phóng tồn kho & nhả IMEI về IN_STOCK)")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> cancelPendingPosOrder(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId,
            @RequestBody(required = false) Map<String, String> body
    ) {
        String reason = body != null ? body.get("reason") : null;
        return ResponseEntity.ok(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(200)
                .message("Đã hủy phiên chờ thanh toán VietQR và hoàn trả tồn kho / IMEI.")
                .data(posService.cancelPendingPosQrOrder(currentUser, orderId, reason))
                .build());
    }
}
