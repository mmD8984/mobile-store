package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.ReviewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;

    @GetMapping("/api/v1/reviews/product/{productId}")
    public ResponseEntity<ApiResponse<ReviewService.ProductReviewsPageDto>> getProductReviews(
            @PathVariable Long productId,
            @RequestParam(required = false) Integer rating,
            @RequestParam(required = false) Boolean hasMedia,
            @RequestParam(defaultValue = "NEWEST") String sortBy,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "6") int size,
            @AuthenticationPrincipal User optionalViewer
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                reviewService.getPublicProductReviews(productId, rating, hasMedia, sortBy, page, size, optionalViewer)
        ));
    }

    @GetMapping("/api/v1/reviews/eligible-items")
    public ResponseEntity<ApiResponse<List<ReviewService.EligibleOrderItemForReviewDto>>> getEligibleItems(
            @AuthenticationPrincipal User customer,
            @RequestParam(required = false) Long productId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(reviewService.getEligibleOrderItemsForReview(customer, productId)));
    }

    @PostMapping(value = "/api/v1/reviews/upload-media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadReviewMedia(
            @AuthenticationPrincipal User customer,
            @RequestParam("file") MultipartFile file
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã tải lên tệp hình ảnh/video thực tế.",
                reviewService.uploadReviewMedia(customer, file)
        ));
    }

    @PostMapping("/api/v1/reviews")
    public ResponseEntity<ApiResponse<ReviewService.ReviewItemDto>> createReview(
            @AuthenticationPrincipal User customer,
            @Valid @RequestBody ReviewService.CreateReviewRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(
                "Cảm ơn bạn đã gửi đánh giá sản phẩm đã mua!",
                reviewService.createVerifiedPurchaseReview(customer, req)
        ));
    }

    @GetMapping("/api/v1/reviews/my-reviews")
    public ResponseEntity<ApiResponse<List<ReviewService.ReviewItemDto>>> getMyReviews(
            @AuthenticationPrincipal User customer
    ) {
        return ResponseEntity.ok(ApiResponse.ok(reviewService.getMyReviews(customer)));
    }

    @PutMapping("/api/v1/reviews/{reviewId}")
    public ResponseEntity<ApiResponse<ReviewService.ReviewItemDto>> updateMyReview(
            @AuthenticationPrincipal User customer,
            @PathVariable Long reviewId,
            @Valid @RequestBody ReviewService.UpdateReviewRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã cập nhật đánh giá sản phẩm.",
                reviewService.updateOwnReview(customer, reviewId, req)
        ));
    }

    @DeleteMapping("/api/v1/reviews/{reviewId}")
    public ResponseEntity<ApiResponse<Void>> deleteMyReview(
            @AuthenticationPrincipal User customer,
            @PathVariable Long reviewId
    ) {
        reviewService.deleteOwnReview(customer, reviewId);
        return ResponseEntity.ok(ApiResponse.ok("Đã xóa đánh giá sản phẩm.", null));
    }

    @PostMapping("/api/v1/reviews/{reviewId}/helpful")
    public ResponseEntity<ApiResponse<Map<String, Object>>> markHelpful(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long reviewId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(reviewService.markReviewHelpful(currentUser, reviewId)));
    }

    @PostMapping("/api/v1/reviews/{reviewId}/report")
    public ResponseEntity<ApiResponse<Map<String, Object>>> reportViolation(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long reviewId,
            @Valid @RequestBody ReviewService.ReportReviewRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã ghi nhận báo cáo đánh giá vi phạm để quản trị viên xem xét.",
                reviewService.reportReviewViolation(currentUser, reviewId, req)
        ));
    }

    // --- ADMIN MODERATION (CN 34) ---

    @GetMapping("/api/v1/admin/reviews")
    public ResponseEntity<ApiResponse<List<ReviewService.ReviewItemDto>>> getAllReviewsAdmin(
            @AuthenticationPrincipal User admin,
            @RequestParam(required = false) String moderationStatus,
            @RequestParam(required = false) Integer rating,
            @RequestParam(required = false) Boolean reportedOnly,
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                reviewService.getAllReviewsForAdmin(admin, moderationStatus, rating, reportedOnly, keyword)
        ));
    }

    @PatchMapping("/api/v1/admin/reviews/{reviewId}/moderate")
    public ResponseEntity<ApiResponse<ReviewService.ReviewItemDto>> moderateReviewAdmin(
            @AuthenticationPrincipal User admin,
            @PathVariable Long reviewId,
            @Valid @RequestBody ReviewService.ModerateReviewRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã cập nhật trạng thái kiểm duyệt đánh giá.",
                reviewService.moderateReviewByAdmin(admin, reviewId, req)
        ));
    }

    @PatchMapping("/api/v1/admin/reviews/{reviewId}/dismiss-reports")
    public ResponseEntity<ApiResponse<ReviewService.ReviewItemDto>> dismissReportsAdmin(
            @AuthenticationPrincipal User admin,
            @PathVariable Long reviewId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã xóa cờ báo cáo vi phạm cho đánh giá hợp lệ.",
                reviewService.dismissReportsByAdmin(admin, reviewId)
        ));
    }

    @DeleteMapping("/api/v1/admin/reviews/{reviewId}")
    public ResponseEntity<ApiResponse<Void>> deleteReviewAdmin(
            @AuthenticationPrincipal User admin,
            @PathVariable Long reviewId
    ) {
        reviewService.deleteReviewByAdmin(admin, reviewId);
        return ResponseEntity.ok(ApiResponse.ok("Đã gỡ bỏ vĩnh viễn đánh giá vi phạm.", null));
    }
}
