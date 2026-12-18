package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "CN 25, CN 29 & PWA - Thông báo Người dùng & Đăng ký Web Push",
    description = "API xem thông báo đơn hàng (Click & Collect sẵn sàng, giao hàng, hoàn tiền) và đăng ký PWA Web Push"
)
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    @Operation(summary = "1. Lấy danh sách thông báo và số thông báo chưa đọc")
    public ResponseEntity<ApiResponse<NotificationService.NotificationListDto>> getMyNotifications(
            @AuthenticationPrincipal User currentUser
    ) {
        return ResponseEntity.ok(ApiResponse.<NotificationService.NotificationListDto>builder()
                .status(200)
                .message("Lấy danh sách thông báo thành công.")
                .data(notificationService.getMyNotifications(currentUser))
                .build());
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "2. Đánh dấu đã đọc một thông báo")
    public ResponseEntity<ApiResponse<Void>> markRead(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long id
    ) {
        notificationService.markAsRead(currentUser, id);
        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .status(200)
                .message("Đã đánh dấu đọc thông báo.")
                .build());
    }

    @PatchMapping("/read-all")
    @Operation(summary = "3. Đánh dấu đã đọc tất cả thông báo")
    public ResponseEntity<ApiResponse<Void>> markAllRead(
            @AuthenticationPrincipal User currentUser
    ) {
        notificationService.markAllAsRead(currentUser);
        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .status(200)
                .message("Đã đánh dấu đọc toàn bộ thông báo.")
                .build());
    }

    @PostMapping("/push-subscriptions")
    @Operation(summary = "4. Đăng ký thiết bị nhận thông báo đẩy PWA Web Push")
    public ResponseEntity<ApiResponse<Map<String, Object>>> registerPush(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody NotificationService.RegisterPushSubscriptionRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<Map<String, Object>>builder()
                .status(200)
                .message("Đăng ký nhận thông báo đẩy thành công.")
                .data(notificationService.registerPushSubscription(currentUser, request))
                .build());
    }
}
