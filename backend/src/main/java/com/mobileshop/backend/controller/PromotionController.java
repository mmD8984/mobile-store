package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.PromotionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class PromotionController {

    private final PromotionService promotionService;

    @GetMapping("/api/v1/promotions/flash-sales/live")
    public ResponseEntity<ApiResponse<List<PromotionService.FlashSaleCampaignDto>>> getLiveFlashSales() {
        return ResponseEntity.ok(ApiResponse.ok(promotionService.getLiveFlashSales()));
    }

    @GetMapping("/api/v1/promotions/vouchers/available")
    public ResponseEntity<ApiResponse<List<PromotionService.VoucherPublicDto>>> getAvailableVouchers(
            @AuthenticationPrincipal User optionalUser
    ) {
        return ResponseEntity.ok(ApiResponse.ok(promotionService.getAvailableVouchers(optionalUser)));
    }

    @PostMapping("/api/v1/promotions/vouchers/preview")
    public ResponseEntity<ApiResponse<PromotionService.VoucherPreviewResultDto>> previewVoucher(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody PromotionService.PreviewVoucherRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(promotionService.previewVoucher(currentUser, req)));
    }

    // --- ADMIN CRUD ---

    @GetMapping("/api/v1/admin/promotions/vouchers")
    public ResponseEntity<ApiResponse<List<PromotionService.VoucherPublicDto>>> getAllVouchersAdmin(
            @AuthenticationPrincipal User admin
    ) {
        return ResponseEntity.ok(ApiResponse.ok(promotionService.getAllVouchersAdmin(admin)));
    }

    @PostMapping("/api/v1/admin/promotions/vouchers")
    public ResponseEntity<ApiResponse<PromotionService.VoucherPublicDto>> createVoucherAdmin(
            @AuthenticationPrincipal User admin,
            @Valid @RequestBody PromotionService.UpsertVoucherRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Tạo mã ưu đãi thành công.", promotionService.createVoucherAdmin(admin, req)));
    }

    @PutMapping("/api/v1/admin/promotions/vouchers/{id}")
    public ResponseEntity<ApiResponse<PromotionService.VoucherPublicDto>> updateVoucherAdmin(
            @AuthenticationPrincipal User admin,
            @PathVariable Long id,
            @Valid @RequestBody PromotionService.UpsertVoucherRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Cập nhật mã ưu đãi thành công.",
                promotionService.updateVoucherAdmin(admin, id, req)
        ));
    }

    @GetMapping("/api/v1/admin/promotions/flash-sales")
    public ResponseEntity<ApiResponse<List<PromotionService.FlashSaleCampaignDto>>> getAllFlashSalesAdmin(
            @AuthenticationPrincipal User admin
    ) {
        return ResponseEntity.ok(ApiResponse.ok(promotionService.getAllFlashCampaignsAdmin(admin)));
    }

    @PostMapping("/api/v1/admin/promotions/flash-sales")
    public ResponseEntity<ApiResponse<PromotionService.FlashSaleCampaignDto>> createFlashSaleAdmin(
            @AuthenticationPrincipal User admin,
            @Valid @RequestBody PromotionService.UpsertFlashSaleCampaignRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Tạo chiến dịch Flash Sale thành công.", promotionService.createFlashCampaignAdmin(admin, req)));
    }

    @PutMapping("/api/v1/admin/promotions/flash-sales/{id}")
    public ResponseEntity<ApiResponse<PromotionService.FlashSaleCampaignDto>> updateFlashSaleAdmin(
            @AuthenticationPrincipal User admin,
            @PathVariable Long id,
            @Valid @RequestBody PromotionService.UpsertFlashSaleCampaignRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Cập nhật chiến dịch Flash Sale thành công.",
                promotionService.updateFlashCampaignAdmin(admin, id, req)
        ));
    }
}
