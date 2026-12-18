package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.dto.response.StoreResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.AdminStoreAndStaffService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "CN 17 & CN 18 - Admin: Quản lý Mạng lưới Cửa hàng & Phân công Nhân sự Chi nhánh",
    description = "API quản lý showroom, cờ Kho Tổng (is_main_store), tạo/điều chuyển nhân sự STAFF/ADMIN và khóa phiên tức thì"
)
public class AdminStoreAndStaffController {

    private final AdminStoreAndStaffService service;

    @Data
    public static class StoreStatusPatchRequest {
        private Boolean isActive;
    }

    // --- CN 17: Stores ---
    @GetMapping("/stores")
    @Operation(summary = "1. Xem & tìm kiếm toàn bộ mạng lưới showroom (bao gồm tạm đóng cửa)")
    public ResponseEntity<ApiResponse<List<StoreResponse>>> getStores(
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(ApiResponse.<List<StoreResponse>>builder()
                .status(200)
                .message("Lấy danh sách mạng lưới cửa hàng thành công.")
                .data(service.getAllStoresAdmin(keyword))
                .build());
    }

    @PostMapping("/stores")
    @Operation(summary = "2. Thêm mới chi nhánh / showroom")
    public ResponseEntity<ApiResponse<StoreResponse>> createStore(
            @Valid @RequestBody AdminStoreAndStaffService.UpsertStoreRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<StoreResponse>builder()
                .status(201)
                .message("Thêm mới cửa hàng / showroom thành công.")
                .data(service.createStore(request))
                .build());
    }

    @PutMapping("/stores/{storeId}")
    @Operation(summary = "3. Cập nhật thông tin cửa hàng, tọa độ GPS, giờ mở cửa & cờ Kho Tổng")
    public ResponseEntity<ApiResponse<StoreResponse>> updateStore(
            @PathVariable Long storeId,
            @Valid @RequestBody AdminStoreAndStaffService.UpsertStoreRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<StoreResponse>builder()
                .status(200)
                .message("Cập nhật thông tin cửa hàng thành công.")
                .data(service.updateStore(storeId, request))
                .build());
    }

    @PatchMapping("/stores/{storeId}/status")
    @Operation(summary = "4. Bật/tắt trạng thái hoạt động của cửa hàng (chặn đóng nếu còn đơn đang xử lý)")
    public ResponseEntity<ApiResponse<StoreResponse>> toggleStoreStatus(
            @PathVariable Long storeId,
            @RequestBody StoreStatusPatchRequest request
    ) {
        boolean active = request.getIsActive() != null ? request.getIsActive() : true;
        return ResponseEntity.ok(ApiResponse.<StoreResponse>builder()
                .status(200)
                .message(active ? "Đã mở hoạt động lại cửa hàng." : "Đã tạm đóng cửa hàng.")
                .data(service.toggleStoreStatus(storeId, active))
                .build());
    }

    // --- CN 18: Staff & Branch Assignment ---
    @GetMapping("/staff")
    @Operation(summary = "5. Xem & lọc danh sách nhân sự toàn chuỗi (STAFF & ADMIN)")
    public ResponseEntity<ApiResponse<List<AdminStoreAndStaffService.StaffMemberDto>>> getStaffList(
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(ApiResponse.<List<AdminStoreAndStaffService.StaffMemberDto>>builder()
                .status(200)
                .message("Lấy danh sách nhân sự thành công.")
                .data(service.getAllStaffAndAdmins(storeId, role, status, keyword))
                .build());
    }

    @PostMapping("/staff")
    @Operation(summary = "6. Tạo mới tài khoản nhân sự STAFF (gắn store_id) hoặc ADMIN theo SĐT hoặc Google")
    public ResponseEntity<ApiResponse<AdminStoreAndStaffService.StaffMemberDto>> createStaff(
            @AuthenticationPrincipal User currentAdmin,
            @Valid @RequestBody AdminStoreAndStaffService.CreateStaffRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<AdminStoreAndStaffService.StaffMemberDto>builder()
                .status(201)
                .message("Tạo tài khoản nhân sự và phân quyền thành công.")
                .data(service.createStaffOrAdmin(currentAdmin, request))
                .build());
    }

    @PutMapping("/staff/{staffId}")
    @Operation(summary = "7. Cập nhật thông tin hồ sơ nhân sự (họ tên, mã nhân viên, chức danh)")
    public ResponseEntity<ApiResponse<AdminStoreAndStaffService.StaffMemberDto>> updateStaff(
            @PathVariable Long staffId,
            @Valid @RequestBody AdminStoreAndStaffService.UpdateStaffRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<AdminStoreAndStaffService.StaffMemberDto>builder()
                .status(200)
                .message("Cập nhật thông tin nhân sự thành công.")
                .data(service.updateStaffInfo(staffId, request))
                .build());
    }

    @PatchMapping("/staff/{staffId}/transfer-store")
    @Operation(summary = "8. Điều chuyển nhân viên STAFF sang chi nhánh khác & lưu lịch sử")
    public ResponseEntity<ApiResponse<AdminStoreAndStaffService.StaffMemberDto>> transferStore(
            @AuthenticationPrincipal User currentAdmin,
            @PathVariable Long staffId,
            @Valid @RequestBody AdminStoreAndStaffService.TransferStoreRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<AdminStoreAndStaffService.StaffMemberDto>builder()
                .status(200)
                .message("Điều chuyển chi nhánh cho nhân viên thành công.")
                .data(service.transferStaffBranch(currentAdmin, staffId, request))
                .build());
    }

    @PatchMapping("/staff/{staffId}/status")
    @Operation(summary = "9. Khóa hoặc mở khóa tài khoản nhân viên (thu hồi ngay phiên JWT hiện tại khi khóa)")
    public ResponseEntity<ApiResponse<AdminStoreAndStaffService.StaffMemberDto>> updateStaffStatus(
            @AuthenticationPrincipal User currentAdmin,
            @PathVariable Long staffId,
            @Valid @RequestBody AdminStoreAndStaffService.UpdateStaffStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.<AdminStoreAndStaffService.StaffMemberDto>builder()
                .status(200)
                .message("Cập nhật trạng thái tài khoản nhân sự thành công.")
                .data(service.updateStaffStatus(currentAdmin, staffId, request))
                .build());
    }

    @GetMapping("/staff/assignments")
    @Operation(summary = "10. Xem lịch sử phân công & điều chuyển nhân sự chi nhánh")
    public ResponseEntity<ApiResponse<List<AdminStoreAndStaffService.StaffAssignmentHistoryDto>>> getAssignmentHistory(
            @RequestParam(required = false) Long staffUserId
    ) {
        return ResponseEntity.ok(ApiResponse.<List<AdminStoreAndStaffService.StaffAssignmentHistoryDto>>builder()
                .status(200)
                .message("Lấy lịch sử phân công nhân sự thành công.")
                .data(service.getAssignmentHistory(staffUserId))
                .build());
    }
}
