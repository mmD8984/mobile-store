package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.security.StoreScopeGuard;
import jakarta.validation.constraints.*;
import lombok.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * CN 31, CN 32, CN 33, CN 34:
 * - Xem điểm Rating, biểu đồ phân bổ 1-5 sao, lọc sao & ảnh/video, sắp xếp mới nhất / hữu ích nhất, báo cáo vi phạm.
 * - Đánh giá sản phẩm đã mua (kiểm tra cứng đơn hàng COMPLETED chống spam 100%) + tải ảnh/video thực tế.
 * - Khách hàng chỉnh sửa đánh giá tối đa 01 lần trong 07 ngày (cấu hình qua system_configs) & xóa đánh giá.
 * - Admin kiểm duyệt, ẩn/duyệt đánh giá vi phạm & đồng bộ điểm sao trung bình tự động qua Trigger PostgreSQL.
 */
@Service
@RequiredArgsConstructor
public class ReviewService {

    private static final Set<String> ALLOWED_IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final Set<String> ALLOWED_VIDEO_TYPES = Set.of("video/mp4", "video/webm");
    private static final long MAX_REVIEW_MEDIA_BYTES = 15L * 1024 * 1024; // 15 MB

    private final ProductReviewRepository productReviewRepository;
    private final ProductReviewMediaRepository productReviewMediaRepository;
    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final SystemConfigService systemConfigService;
    private final StoreScopeGuard storeScopeGuard;

    @Value("${app.upload.dir:uploads}")
    private String uploadBaseDir;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReviewMediaInput {
        @NotBlank(message = "Đường dẫn tệp đính kèm không được để trống")
        private String mediaUrl;
        private String mediaType = "IMAGE";
        private String thumbnailUrl;
    }

    @Data
    public static class CreateReviewRequest {
        @NotNull(message = "Mã dòng đơn hàng đã mua (orderItemId) là bắt buộc")
        private Long orderItemId;

        @NotNull(message = "Số sao đánh giá là bắt buộc")
        @Min(value = 1, message = "Số sao tối thiểu là 1")
        @Max(value = 5, message = "Số sao tối đa là 5")
        private Short rating;

        @NotBlank(message = "Nội dung nhận xét không được để trống")
        @Size(min = 10, max = 2000, message = "Nội dung nhận xét phải từ 10 đến 2.000 ký tự")
        private String content;

        @Size(max = 6, message = "Tối đa 6 hình ảnh hoặc video đính kèm mỗi đánh giá")
        private List<ReviewMediaInput> media;
    }

    @Data
    public static class UpdateReviewRequest {
        @NotNull(message = "Số sao đánh giá là bắt buộc")
        @Min(1)
        @Max(5)
        private Short rating;

        @NotBlank(message = "Nội dung nhận xét không được để trống")
        @Size(min = 10, max = 2000, message = "Nội dung nhận xét phải từ 10 đến 2.000 ký tự")
        private String content;

        @Size(max = 6)
        private List<ReviewMediaInput> media;
    }

    @Data
    public static class ReportReviewRequest {
        @NotBlank(message = "Vui lòng chọn hoặc nhập lý do báo cáo vi phạm")
        @Size(min = 3, max = 255)
        private String reason;
    }

    @Data
    public static class ModerateReviewRequest {
        @NotBlank(message = "Trạng thái kiểm duyệt là bắt buộc (APPROVED | HIDDEN)")
        private String moderationStatus;

        @Size(max = 255)
        private String moderationReason;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EligibleOrderItemForReviewDto {
        private Long orderItemId;
        private Long orderId;
        private String orderCode;
        private Long productId;
        private String productSlug;
        private String productName;
        private Long skuId;
        private String skuName;
        private String thumbnailUrl;
        private Instant completedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReviewMediaDto {
        private Long id;
        private String mediaType;
        private String mediaUrl;
        private String thumbnailUrl;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReviewItemDto {
        private Long id;
        private Long productId;
        private String productSlug;
        private String productName;
        private Long skuId;
        private String skuName;
        private Long orderId;
        private Long orderItemId;
        private Long userId;
        private String reviewerName;
        private Short rating;
        private String content;
        private Boolean isVerifiedPurchase;
        private Boolean isEdited;
        private Short editCount;
        private Boolean canOwnerEdit;
        private Instant editDeadlineAt;
        private Integer helpfulCount;
        private Integer reportedCount;
        private List<Map<String, Object>> reportedReasons;
        private String moderationStatus;
        private String moderationReason;
        private List<ReviewMediaDto> media;
        private Instant createdAt;
        private Instant updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StarBucketDto {
        private int star;
        private long count;
        private double percentage;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProductReviewsPageDto {
        private Long productId;
        private BigDecimal ratingAvg;
        private long totalReviews;
        private long withMediaCount;
        private List<StarBucketDto> starDistribution;
        private List<ReviewItemDto> items;
        private int page;
        private int size;
        private long filteredTotalElements;
        private int totalPages;
    }

    // =========================================================================
    // 1. PUBLIC PRODUCT REVIEWS & DISTRIBUTION CHART (CN 31)
    // =========================================================================

    @Transactional(readOnly = true)
    public ProductReviewsPageDto getPublicProductReviews(
            Long productId,
            Integer ratingFilter,
            Boolean hasMediaFilter,
            String sortBy,
            int page,
            int size,
            User optionalViewer
    ) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm #" + productId));

        List<ProductReview> allApproved = productReviewRepository.findApprovedByProductId(productId);
        List<Long> allIds = allApproved.stream().map(ProductReview::getId).toList();
        Map<Long, List<ProductReviewMedia>> mediaByReview = allIds.isEmpty()
                ? Map.of()
                : productReviewMediaRepository.findByReviewIdInOrderByDisplayOrderAscIdAsc(allIds).stream()
                        .collect(Collectors.groupingBy(ProductReviewMedia::getReviewId));

        long totalApproved = allApproved.size();
        Map<Integer, Long> countByStar = new HashMap<>();
        long mediaReviewsCount = 0;
        long sumRating = 0;

        for (ProductReview r : allApproved) {
            int st = r.getRating();
            countByStar.merge(st, 1L, Long::sum);
            sumRating += st;
            if (!mediaByReview.getOrDefault(r.getId(), List.of()).isEmpty()) {
                mediaReviewsCount++;
            }
        }

        List<StarBucketDto> buckets = new ArrayList<>();
        for (int star = 5; star >= 1; star--) {
            long c = countByStar.getOrDefault(star, 0L);
            double pct = totalApproved > 0 ? Math.round((c * 1000.0) / totalApproved) / 10.0 : 0.0;
            buckets.add(StarBucketDto.builder().star(star).count(c).percentage(pct).build());
        }

        BigDecimal avg = totalApproved > 0
                ? BigDecimal.valueOf(sumRating).divide(BigDecimal.valueOf(totalApproved), 2, RoundingMode.HALF_UP)
                : (product.getRatingAvg() != null ? product.getRatingAvg() : BigDecimal.ZERO);

        List<ProductReview> filtered = allApproved.stream()
                .filter(r -> {
                    if (ratingFilter != null && r.getRating().intValue() != ratingFilter) {
                        return false;
                    }
                    if (Boolean.TRUE.equals(hasMediaFilter) && mediaByReview.getOrDefault(r.getId(), List.of()).isEmpty()) {
                        return false;
                    }
                    return true;
                })
                .sorted((a, b) -> {
                    if ("HELPFUL_DESC".equalsIgnoreCase(sortBy)) {
                        int cmp = Integer.compare(b.getHelpfulCount(), a.getHelpfulCount());
                        if (cmp != 0) return cmp;
                    }
                    int tCmp = b.getCreatedAt().compareTo(a.getCreatedAt());
                    return tCmp != 0 ? tCmp : Long.compare(b.getId(), a.getId());
                })
                .toList();

        int safePage = Math.max(0, page);
        int safeSize = Math.min(50, Math.max(1, size));
        int from = Math.min(safePage * safeSize, filtered.size());
        int to = Math.min(from + safeSize, filtered.size());
        int totalPages = filtered.isEmpty() ? 0 : (int) Math.ceil((double) filtered.size() / safeSize);

        Long viewerId = optionalViewer != null ? optionalViewer.getId() : null;
        List<ReviewItemDto> pageDtos = filtered.subList(from, to).stream()
                .map(r -> mapReviewToDto(r, mediaByReview.getOrDefault(r.getId(), List.of()), viewerId, false))
                .toList();

        return ProductReviewsPageDto.builder()
                .productId(productId)
                .ratingAvg(avg)
                .totalReviews(totalApproved)
                .withMediaCount(mediaReviewsCount)
                .starDistribution(buckets)
                .items(pageDtos)
                .page(safePage)
                .size(safeSize)
                .filteredTotalElements(filtered.size())
                .totalPages(totalPages)
                .build();
    }

    // =========================================================================
    // 2. CUSTOMER VERIFIED PURCHASE REVIEW, EDIT (1x / 7 DAYS) & DELETE (CN 32, CN 33)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<EligibleOrderItemForReviewDto> getEligibleOrderItemsForReview(User customer, Long optionalProductId) {
        storeScopeGuard.requireAuthenticated(customer);
        List<OrderItem> completedItems = orderItemRepository
                .findCompletedOrderItemsByUserAndOptionalProduct(customer.getId(), optionalProductId);
        if (completedItems.isEmpty()) {
            return List.of();
        }

        Set<Long> reviewedOrderItemIds = productReviewRepository.findByUserIdWithDetails(customer.getId()).stream()
                .map(ProductReview::getOrderItemId)
                .collect(Collectors.toSet());

        Map<Long, Order> orderMap = orderRepository.findAllById(
                completedItems.stream().map(OrderItem::getOrderId).collect(Collectors.toSet())
        ).stream().collect(Collectors.toMap(Order::getId, o -> o));

        return completedItems.stream()
                .filter(oi -> !reviewedOrderItemIds.contains(oi.getId()))
                .map(oi -> {
                    Order ord = orderMap.get(oi.getOrderId());
                    ProductSku sku = oi.getSku();
                    Product prod = sku.getProduct();
                    return EligibleOrderItemForReviewDto.builder()
                            .orderItemId(oi.getId())
                            .orderId(oi.getOrderId())
                            .orderCode(ord != null ? ord.getOrderCode() : ("#" + oi.getOrderId()))
                            .productId(prod.getId())
                            .productSlug(prod.getSlug())
                            .productName(oi.getProductNameSnapshot())
                            .skuId(sku.getId())
                            .skuName(oi.getSkuNameSnapshot())
                            .thumbnailUrl(oi.getThumbnailUrlSnapshot() != null ? oi.getThumbnailUrlSnapshot() : prod.getThumbnailUrl())
                            .completedAt(ord != null ? ord.getCompletedAt() : oi.getCreatedAt())
                            .build();
                })
                .toList();
    }

    public Map<String, String> uploadReviewMedia(User customer, MultipartFile file) {
        storeScopeGuard.requireAuthenticated(customer);
        if (file == null || file.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Vui lòng chọn tệp hình ảnh hoặc video.");
        }
        if (file.getSize() > MAX_REVIEW_MEDIA_BYTES) {
            throw new AppException(HttpStatus.BAD_REQUEST, "FILE_TOO_LARGE",
                    "Dung lượng tệp đính kèm không được vượt quá 15MB.");
        }

        String contentType = file.getContentType() != null ? file.getContentType().toLowerCase(Locale.ROOT) : "";
        String mediaType;
        String ext;
        if (ALLOWED_IMAGE_TYPES.contains(contentType)) {
            mediaType = "IMAGE";
            ext = contentType.contains("png") ? ".png" : (contentType.contains("webp") ? ".webp" : ".jpg");
        } else if (ALLOWED_VIDEO_TYPES.contains(contentType)) {
            mediaType = "VIDEO";
            ext = contentType.contains("webm") ? ".webm" : ".mp4";
        } else {
            throw new AppException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_MEDIA_TYPE",
                    "Chỉ hỗ trợ định dạng ảnh (JPG, PNG, WEBP) hoặc video thực tế (MP4, WEBM).");
        }

        try {
            Path targetDir = Paths.get(uploadBaseDir, "reviews").toAbsolutePath().normalize();
            Files.createDirectories(targetDir);
            String filename = "rev-" + UUID.randomUUID() + ext;
            Path dest = targetDir.resolve(filename).normalize();
            if (!dest.startsWith(targetDir)) {
                throw new AppException(HttpStatus.BAD_REQUEST, "Tên tệp tải lên không hợp lệ.");
            }
            file.transferTo(dest.toFile());
            return Map.of(
                    "mediaUrl", "/uploads/reviews/" + filename,
                    "mediaType", mediaType
            );
        } catch (IOException e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "UPLOAD_FAILED",
                    "Không thể lưu tệp đính kèm đánh giá.");
        }
    }

    @Transactional
    public ReviewItemDto createVerifiedPurchaseReview(User customer, CreateReviewRequest req) {
        storeScopeGuard.requireAuthenticated(customer);

        OrderItem orderItem = orderItemRepository.findById(req.getOrderItemId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ORDER_ITEM_NOT_FOUND",
                        "Không tìm thấy sản phẩm đã mua cần đánh giá."));
        Order order = orderRepository.findById(orderItem.getOrderId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        // CN 32 Bước 2: Ràng buộc cứng — Đơn phải thuộc tài khoản đang đăng nhập và đã đạt trạng thái COMPLETED!
        if (!customer.getId().equals(order.getUserId())) {
            throw new AppException(HttpStatus.FORBIDDEN, "REVIEW_ORDER_OWNERSHIP_VIOLATION",
                    "Bạn chỉ được phép gửi đánh giá cho đơn hàng do chính tài khoản của bạn đã mua.");
        }
        if (!"COMPLETED".equals(order.getOrderStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "ORDER_NOT_COMPLETED",
                    "Chỉ những đơn hàng đã giao nhận hoàn tất (COMPLETED) mới được gửi đánh giá sản phẩm.");
        }
        if (productReviewRepository.existsByUser_IdAndOrderItemId(customer.getId(), orderItem.getId())) {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_REVIEW",
                    "Bạn đã gửi đánh giá cho sản phẩm này trong đơn hàng " + order.getOrderCode() + " trước đó.");
        }

        ProductSku sku = orderItem.getSku();
        boolean requireModeration = systemConfigService.getBoolean("REVIEW_REQUIRE_MODERATION", false);

        ProductReview saved = productReviewRepository.save(ProductReview.builder()
                .productId(sku.getProduct().getId())
                .sku(sku)
                .user(customer)
                .orderId(order.getId())
                .orderItemId(orderItem.getId())
                .rating(req.getRating())
                .content(req.getContent().trim())
                .isVerifiedPurchase(true)
                .isEdited(false)
                .editCount((short) 0)
                .helpfulCount(0)
                .reportedCount(0)
                .moderationStatus(requireModeration ? "PENDING" : "APPROVED")
                .build());

        List<ProductReviewMedia> savedMedia = saveMediaList(saved.getId(), req.getMedia());
        ProductReview reloaded = productReviewRepository.findByIdWithDetails(saved.getId()).orElse(saved);
        return mapReviewToDto(reloaded, savedMedia, customer.getId(), false);
    }

    @Transactional(readOnly = true)
    public List<ReviewItemDto> getMyReviews(User customer) {
        storeScopeGuard.requireAuthenticated(customer);
        List<ProductReview> reviews = productReviewRepository.findByUserIdWithDetails(customer.getId());
        if (reviews.isEmpty()) return List.of();
        Map<Long, List<ProductReviewMedia>> mediaMap = productReviewMediaRepository
                .findByReviewIdInOrderByDisplayOrderAscIdAsc(reviews.stream().map(ProductReview::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(ProductReviewMedia::getReviewId));

        return reviews.stream()
                .map(r -> mapReviewToDto(r, mediaMap.getOrDefault(r.getId(), List.of()), customer.getId(), false))
                .toList();
    }

    /**
     * CN 33 Bước 2-4: Khách hàng chỉnh sửa đánh giá tối đa 01 lần trong vòng 07 ngày kể từ lúc gửi.
     */
    @Transactional
    public ReviewItemDto updateOwnReview(User customer, Long reviewId, UpdateReviewRequest req) {
        storeScopeGuard.requireAuthenticated(customer);
        ProductReview review = productReviewRepository.findByIdWithDetails(reviewId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "REVIEW_NOT_FOUND", "Không tìm thấy đánh giá."));

        if (!customer.getId().equals(review.getUser().getId())) {
            throw new AppException(HttpStatus.FORBIDDEN, "REVIEW_OWNERSHIP_VIOLATION",
                    "Bạn chỉ được phép chỉnh sửa đánh giá của chính mình.");
        }

        int maxEdits = systemConfigService.getInt("REVIEW_MAX_EDIT_COUNT", 1);
        int windowDays = systemConfigService.getInt("REVIEW_EDIT_WINDOW_DAYS", 7);

        if (review.getEditCount() >= maxEdits) {
            throw new AppException(HttpStatus.CONFLICT, "REVIEW_EDIT_LIMIT_REACHED",
                    "Mỗi đánh giá chỉ được phép chỉnh sửa tối đa " + maxEdits + " lần.");
        }

        Instant deadline = review.getCreatedAt().plus(Duration.ofDays(windowDays));
        if (Instant.now().isAfter(deadline)) {
            throw new AppException(HttpStatus.CONFLICT, "REVIEW_EDIT_WINDOW_EXPIRED",
                    "Đã quá thời hạn " + windowDays + " ngày kể từ ngày đăng nên không thể chỉnh sửa đánh giá này.");
        }

        boolean requireModeration = systemConfigService.getBoolean("REVIEW_REQUIRE_MODERATION", false);
        review.setRating(req.getRating());
        review.setContent(req.getContent().trim());
        review.setIsEdited(true);
        review.setEditCount((short) (review.getEditCount() + 1));
        if (requireModeration) {
            review.setModerationStatus("PENDING");
        }
        productReviewRepository.save(review);

        List<ProductReviewMedia> updatedMedia;
        if (req.getMedia() != null) {
            productReviewMediaRepository.deleteByReviewId(review.getId());
            updatedMedia = saveMediaList(review.getId(), req.getMedia());
        } else {
            updatedMedia = productReviewMediaRepository.findByReviewIdOrderByDisplayOrderAscIdAsc(review.getId());
        }

        return mapReviewToDto(review, updatedMedia, customer.getId(), false);
    }

    @Transactional
    public void deleteOwnReview(User customer, Long reviewId) {
        storeScopeGuard.requireAuthenticated(customer);
        ProductReview review = productReviewRepository.findById(reviewId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "REVIEW_NOT_FOUND", "Không tìm thấy đánh giá."));
        if (!customer.getId().equals(review.getUser().getId())) {
            throw new AppException(HttpStatus.FORBIDDEN, "REVIEW_OWNERSHIP_VIOLATION",
                    "Bạn chỉ được phép xóa đánh giá của chính mình.");
        }
        productReviewRepository.delete(review);
    }

    @Transactional
    public Map<String, Object> markReviewHelpful(User user, Long reviewId) {
        storeScopeGuard.requireAuthenticated(user);
        ProductReview review = productReviewRepository.findById(reviewId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đánh giá."));
        review.setHelpfulCount(review.getHelpfulCount() + 1);
        productReviewRepository.save(review);
        return Map.of("reviewId", review.getId(), "helpfulCount", review.getHelpfulCount());
    }

    @Transactional
    public Map<String, Object> reportReviewViolation(User reporter, Long reviewId, ReportReviewRequest req) {
        storeScopeGuard.requireAuthenticated(reporter);
        ProductReview review = productReviewRepository.findById(reviewId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đánh giá."));

        List<Map<String, Object>> reasons = review.getReportedReasons() != null
                ? new ArrayList<>(review.getReportedReasons())
                : new ArrayList<>();

        boolean alreadyReported = reasons.stream()
                .anyMatch(m -> String.valueOf(reporter.getId()).equals(String.valueOf(m.get("reporterUserId"))));
        if (alreadyReported) {
            throw new AppException(HttpStatus.CONFLICT, "ALREADY_REPORTED",
                    "Bạn đã gửi báo cáo cho đánh giá này trước đó. Quản trị viên sẽ sớm kiểm tra.");
        }

        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("reporterUserId", reporter.getId());
        entry.put("reason", req.getReason().trim());
        entry.put("reportedAt", Instant.now().toString());
        reasons.add(entry);

        review.setReportedReasons(reasons);
        review.setReportedCount(review.getReportedCount() + 1);
        productReviewRepository.save(review);
        return Map.of("reviewId", review.getId(), "reportedCount", review.getReportedCount());
    }

    // =========================================================================
    // 3. ADMIN REVIEW MODERATION & VIOLATION HANDLING (CN 34)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<ReviewItemDto> getAllReviewsForAdmin(
            User admin,
            String moderationStatus,
            Integer rating,
            Boolean reportedOnly,
            String keyword
    ) {
        storeScopeGuard.requireAdmin(admin);
        List<ProductReview> all = productReviewRepository.findAllForAdminModeration();
        if (all.isEmpty()) return List.of();

        String st = moderationStatus != null ? moderationStatus.trim().toUpperCase(Locale.ROOT) : "";
        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";

        List<ProductReview> filtered = all.stream()
                .filter(r -> {
                    if (!st.isEmpty() && !"ALL".equals(st) && !st.equals(r.getModerationStatus())) return false;
                    if (rating != null && r.getRating().intValue() != rating) return false;
                    if (Boolean.TRUE.equals(reportedOnly) && r.getReportedCount() <= 0) return false;
                    if (!kw.isEmpty()) {
                        boolean matchProd = r.getSku().getProduct().getName().toLowerCase(Locale.ROOT).contains(kw);
                        boolean matchUser = r.getUser().getFullName().toLowerCase(Locale.ROOT).contains(kw);
                        boolean matchContent = r.getContent().toLowerCase(Locale.ROOT).contains(kw);
                        return matchProd || matchUser || matchContent;
                    }
                    return true;
                })
                .toList();

        if (filtered.isEmpty()) return List.of();
        Map<Long, List<ProductReviewMedia>> mediaMap = productReviewMediaRepository
                .findByReviewIdInOrderByDisplayOrderAscIdAsc(filtered.stream().map(ProductReview::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(ProductReviewMedia::getReviewId));

        return filtered.stream()
                .map(r -> mapReviewToDto(r, mediaMap.getOrDefault(r.getId(), List.of()), null, true))
                .toList();
    }

    @Transactional
    public ReviewItemDto moderateReviewByAdmin(User admin, Long reviewId, ModerateReviewRequest req) {
        storeScopeGuard.requireAdmin(admin);
        ProductReview review = productReviewRepository.findByIdWithDetails(reviewId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đánh giá #" + reviewId));

        String target = req.getModerationStatus().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("APPROVED", "HIDDEN", "PENDING").contains(target)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_MODERATION_STATUS",
                    "Trạng thái kiểm duyệt chỉ chấp nhận APPROVED hoặc HIDDEN.");
        }

        review.setModerationStatus(target);
        review.setModeratedByAdminId(admin.getId());
        review.setModerationReason(req.getModerationReason() != null ? req.getModerationReason().trim() : null);
        review.setModeratedAt(Instant.now());
        productReviewRepository.save(review);

        List<ProductReviewMedia> media = productReviewMediaRepository.findByReviewIdOrderByDisplayOrderAscIdAsc(reviewId);
        return mapReviewToDto(review, media, null, true);
    }

    @Transactional
    public ReviewItemDto dismissReportsByAdmin(User admin, Long reviewId) {
        storeScopeGuard.requireAdmin(admin);
        ProductReview review = productReviewRepository.findByIdWithDetails(reviewId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đánh giá #" + reviewId));
        review.setReportedCount(0);
        review.setReportedReasons(new ArrayList<>());
        productReviewRepository.save(review);
        List<ProductReviewMedia> media = productReviewMediaRepository.findByReviewIdOrderByDisplayOrderAscIdAsc(reviewId);
        return mapReviewToDto(review, media, null, true);
    }

    @Transactional
    public void deleteReviewByAdmin(User admin, Long reviewId) {
        storeScopeGuard.requireAdmin(admin);
        ProductReview review = productReviewRepository.findById(reviewId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đánh giá #" + reviewId));
        productReviewRepository.delete(review);
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    private List<ProductReviewMedia> saveMediaList(Long reviewId, List<ReviewMediaInput> inputs) {
        if (inputs == null || inputs.isEmpty()) return List.of();
        List<ProductReviewMedia> list = new ArrayList<>();
        short idx = 0;
        for (ReviewMediaInput in : inputs) {
            if (in == null || in.getMediaUrl() == null || in.getMediaUrl().isBlank()) continue;
            String mType = in.getMediaType() != null && "VIDEO".equalsIgnoreCase(in.getMediaType()) ? "VIDEO" : "IMAGE";
            list.add(productReviewMediaRepository.save(ProductReviewMedia.builder()
                    .reviewId(reviewId)
                    .mediaType(mType)
                    .mediaUrl(in.getMediaUrl().trim())
                    .thumbnailUrl(in.getThumbnailUrl())
                    .displayOrder(idx++)
                    .build()));
        }
        return list;
    }

    private ReviewItemDto mapReviewToDto(
            ProductReview r,
            List<ProductReviewMedia> media,
            Long viewerUserId,
            boolean isAdminView
    ) {
        int maxEdits = systemConfigService.getInt("REVIEW_MAX_EDIT_COUNT", 1);
        int windowDays = systemConfigService.getInt("REVIEW_EDIT_WINDOW_DAYS", 7);
        Instant deadline = r.getCreatedAt().plus(Duration.ofDays(windowDays));
        boolean isOwner = viewerUserId != null && viewerUserId.equals(r.getUser().getId());
        boolean canEdit = isOwner && r.getEditCount() < maxEdits && !Instant.now().isAfter(deadline);

        ProductSku sku = r.getSku();
        Product prod = sku.getProduct();

        return ReviewItemDto.builder()
                .id(r.getId())
                .productId(r.getProductId())
                .productSlug(prod.getSlug())
                .productName(prod.getName())
                .skuId(sku.getId())
                .skuName(sku.getName())
                .orderId(r.getOrderId())
                .orderItemId(r.getOrderItemId())
                .userId(isAdminView || isOwner ? r.getUser().getId() : null)
                .reviewerName(r.getUser().getFullName())
                .rating(r.getRating())
                .content(r.getContent())
                .isVerifiedPurchase(r.getIsVerifiedPurchase())
                .isEdited(r.getIsEdited())
                .editCount(r.getEditCount())
                .canOwnerEdit(canEdit)
                .editDeadlineAt(isOwner ? deadline : null)
                .helpfulCount(r.getHelpfulCount())
                .reportedCount(isAdminView ? r.getReportedCount() : null)
                .reportedReasons(isAdminView ? r.getReportedReasons() : null)
                .moderationStatus(r.getModerationStatus())
                .moderationReason(isAdminView || isOwner ? r.getModerationReason() : null)
                .media(media.stream().map(m -> ReviewMediaDto.builder()
                        .id(m.getId())
                        .mediaType(m.getMediaType())
                        .mediaUrl(m.getMediaUrl())
                        .thumbnailUrl(m.getThumbnailUrl())
                        .build()).toList())
                .createdAt(r.getCreatedAt())
                .updatedAt(r.getUpdatedAt())
                .build();
    }
}
