package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "CN 11, 13, 14, 15, 16 - Đặt hàng Giao Tận nơi, VietQR, Lịch sử Đơn, Hủy Đơn & Điều phối Toàn Chuỗi",
    description = "API Đặt hàng 1-Đơn-1-Kho (Haversine + Pessimistic Lock), VietQR, Xem/Hủy đơn khách hàng và Xử lý đơn Quét 1-N IMEI"
)
public class OrderController {

    private final OrderService orderService;

    // --- CN 11 & CN 13: Customer Checkout ---
    @PostMapping("/orders/evaluate-fulfillment")
    @Operation(summary = "1. Kiểm tra chi nhánh gần nhất đủ 100% giỏ hàng hoặc gợi ý Tách giỏ theo chi nhánh (CN 11)")
    public ResponseEntity<ApiResponse<OrderService.FulfillmentEvaluationDto>> evaluateFulfillment(
            @AuthenticationPrincipal User currentUser,
            @RequestBody OrderService.EvaluateFulfillmentRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<OrderService.FulfillmentEvaluationDto>builder()
                .status(200)
                .message("Đánh giá tồn kho chi nhánh phục vụ giỏ hàng thành công.")
                .data(orderService.evaluateDeliveryFulfillment(currentUser, request))
                .build());
    }

    @PostMapping("/orders/checkout")
    @Operation(summary = "2. Xác nhận đặt hàng giao tận nơi (khóa giữ reserved_quantity & sinh mã VietQR động)")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> placeOrder(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody OrderService.PlaceDeliveryOrderRequest request
    ) {
        OrderService.OrderDetailDto created = orderService.placeDeliveryOrder(currentUser, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(201)
                .message("Đặt hàng thành công! Mã đơn hàng của bạn là " + created.getOrderCode() + ".")
                .data(created)
                .build());
    }

    // --- CN 14 & CN 15: Customer Order History, Detail & Cancel ---
    @GetMapping("/orders/my-orders")
    @Operation(summary = "3. Xem lịch sử đơn hàng của tài khoản đang đăng nhập (CN 14)")
    public ResponseEntity<ApiResponse<List<OrderService.OrderDetailDto>>> getMyOrders(
            @AuthenticationPrincipal User currentUser,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(ApiResponse.<List<OrderService.OrderDetailDto>>builder()
                .status(200)
                .message("Lấy danh sách đơn hàng của bạn thành công.")
                .data(orderService.getCustomerOrders(currentUser, status, keyword))
                .build());
    }

    @GetMapping("/orders/my-orders/{idOrCode}")
    @Operation(summary = "4. Xem chi tiết đơn hàng của khách kèm tiến trình trạng thái & danh sách N mã IMEI (CN 14)")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> getMyOrderDetail(
            @AuthenticationPrincipal User currentUser,
            @PathVariable String idOrCode
    ) {
        return ResponseEntity.ok(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(200)
                .message("Lấy chi tiết đơn hàng thành công.")
                .data(orderService.getCustomerOrderDetail(currentUser, idOrCode))
                .build());
    }

    @PostMapping("/orders/my-orders/{orderId}/cancel")
    @Operation(summary = "5. Khách hàng hủy đơn (PENDING/PREPARING/READY_FOR_PICKUP), nhả tồn kho & gỡ N IMEI (CN 15)")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> cancelMyOrder(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId,
            @Valid @RequestBody OrderService.CancelOrderRequest request
    ) {
        OrderService.OrderDetailDto cancelled = orderService.cancelOrderByCustomer(currentUser, orderId, request);
        return ResponseEntity.ok(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(200)
                .message("Đã hủy đơn hàng " + cancelled.getOrderCode() + " và giải phóng tồn kho thành công.")
                .data(cancelled)
                .build());
    }

    // --- CN 16 & CN 03: Admin (Toàn chuỗi) & Staff (Khóa theo store_id) Order Fulfillment ---
    @GetMapping("/orders/manage")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "6. Xem & lọc danh sách đơn hàng quản trị (ADMIN toàn chuỗi / STAFF khóa cứng theo store_id)")
    public ResponseEntity<ApiResponse<List<OrderService.OrderDetailDto>>> getManagedOrders(
            @AuthenticationPrincipal User currentUser,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) String orderChannel,
            @RequestParam(required = false) String orderStatus,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(ApiResponse.<List<OrderService.OrderDetailDto>>builder()
                .status(200)
                .message("Lấy danh sách đơn hàng điều phối thành công.")
                .data(orderService.getManagedOrders(currentUser, storeId, orderChannel, orderStatus, paymentStatus, keyword))
                .build());
    }

    @GetMapping("/orders/manage/{orderId}")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "7. Xem chi tiết đơn hàng điều phối kèm lịch sử Audit Trail & danh sách IMEI")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> getManagedOrderDetail(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(200)
                .message("Lấy chi tiết đơn hàng thành công.")
                .data(orderService.getManagedOrderDetail(currentUser, orderId))
                .build());
    }

    @PostMapping("/orders/manage/{orderId}/items/{orderItemId}/serials")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "8. Quét gán mã IMEI 15 số từ kho cửa hàng vào dòng OrderItem (CN 16)")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> scanAssignSerial(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId,
            @PathVariable Long orderItemId,
            @Valid @RequestBody OrderService.ScanSerialRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(200)
                .message("Đã quét gán mã IMEI " + request.getSerialNumber().trim() + " vào đơn hàng.")
                .data(orderService.assignSerialToOrderItem(currentUser, orderId, orderItemId, request))
                .build());
    }

    @DeleteMapping("/orders/manage/{orderId}/items/{orderItemId}/serials/{serialNumber}")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "9. Gỡ mã IMEI quét nhầm khỏi dòng OrderItem trước khi xuất giao")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> removeAssignedSerial(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId,
            @PathVariable Long orderItemId,
            @PathVariable String serialNumber
    ) {
        return ResponseEntity.ok(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(200)
                .message("Đã gỡ mã IMEI " + serialNumber + " trả về kho IN_STOCK.")
                .data(orderService.removeSerialFromOrderItem(currentUser, orderId, orderItemId, serialNumber))
                .build());
    }

    @PatchMapping("/orders/manage/{orderId}/status")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "10. Chuyển trạng thái đơn hàng (bắt buộc kiểm tra đủ N mã IMEI hiệu lực trước SHIPPING/COMPLETED)")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> updateOrderStatus(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId,
            @Valid @RequestBody OrderService.UpdateOrderStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(200)
                .message("Đã cập nhật trạng thái đơn sang " + request.getNextStatus() + ".")
                .data(orderService.transitionOrderStatus(currentUser, orderId, request))
                .build());
    }

    @PostMapping("/orders/manage/{orderId}/confirm-cash-payment")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "10b. Nhân viên/Admin xác nhận đã thu đủ tiền mặt tại quầy cho đơn Nhận tại cửa hàng")
    public ResponseEntity<ApiResponse<OrderService.ConfirmCashPaymentResponse>> confirmCashPayment(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId,
            @Valid @RequestBody(required = false) OrderService.ConfirmCashPaymentRequest request
    ) {
        OrderService.ConfirmCashPaymentResponse result = orderService.confirmInStoreCashPayment(currentUser, orderId, request);
        return ResponseEntity.ok(ApiResponse.<OrderService.ConfirmCashPaymentResponse>builder()
                .status(200)
                .message(result.getInfoMessage())
                .data(result)
                .build());
    }

    @PostMapping("/orders/manage/{orderId}/confirm-return-restock")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "11. Quét đối soát đủ 100% N mã IMEI thực nhận của đơn DELIVERY_FAILED để hoàn kho (CN 16 Bước 6)")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> confirmReturnRestock(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId,
            @Valid @RequestBody OrderService.ConfirmReturnRestockRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(200)
                .message("Đã đối soát hoàn kho đủ mã IMEI, trả tồn khả dụng và chuyển đơn sang CANCELLED.")
                .data(orderService.confirmDeliveryFailedReturnRestock(currentUser, orderId, request))
                .build());
    }

    // --- CN 13, CN 15, CN 16: Admin Accounting (Kế toán) ---
    @PatchMapping("/admin/orders/{orderId}/confirm-payment")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "12. Admin (Kế toán) đối soát biến động số dư VietQR & xác nhận thanh toán PAID (CN 13 Bước 5)")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> confirmPayment(
            @AuthenticationPrincipal User adminUser,
            @PathVariable Long orderId,
            @RequestBody(required = false) OrderService.ConfirmPaymentRequest request
    ) {
        OrderService.ConfirmPaymentRequest safeReq = request != null ? request : new OrderService.ConfirmPaymentRequest();
        return ResponseEntity.ok(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(200)
                .message("Đã xác nhận cập nhật trạng thái thanh toán đơn hàng sang PAID.")
                .data(orderService.confirmBankTransferPayment(adminUser, orderId, safeReq))
                .build());
    }

    @PostMapping("/admin/orders/{orderId}/process-refund")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "13. Admin (Kế toán) xử lý hoàn tiền REFUND_PENDING -> REFUNDED / PARTIALLY_REFUNDED (CN 15, CN 16)")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> processRefund(
            @AuthenticationPrincipal User adminUser,
            @PathVariable Long orderId,
            @Valid @RequestBody OrderService.ProcessRefundRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<OrderService.OrderDetailDto>builder()
                .status(200)
                .message("Đã xác nhận xử lý hoàn tiền đơn hàng thành công.")
                .data(orderService.processOrderRefund(adminUser, orderId, request))
                .build());
    }
}
