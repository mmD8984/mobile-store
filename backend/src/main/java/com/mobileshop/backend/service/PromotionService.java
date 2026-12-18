package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.security.StoreScopeGuard;
import jakarta.validation.constraints.*;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * CN 40: Hệ sinh thái Voucher & Chiến dịch Giờ vàng Flash Sale Đếm ngược Thời gian thực.
 * Bảo vệ tuyệt đối số lượng suất bán bằng Pessimistic Lock (SELECT ... FOR UPDATE)
 * và tự động hoàn lượt khi hủy đơn hàng.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PromotionService {

    private final VoucherRepository voucherRepository;
    private final VoucherUsageRepository voucherUsageRepository;
    private final FlashSaleCampaignRepository flashSaleCampaignRepository;
    private final FlashSaleItemRepository flashSaleItemRepository;
    private final ProductSkuRepository productSkuRepository;
    private final OrderItemRepository orderItemRepository;
    private final StoreScopeGuard storeScopeGuard;

    // =========================================================================
    // DTOs
    // =========================================================================

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class VoucherPublicDto {
        private Long id;
        private String code;
        private String name;
        private String description;
        private String discountType;
        private BigDecimal discountValue;
        private BigDecimal maxDiscountAmount;
        private BigDecimal minOrderAmount;
        private Integer totalQuota;
        private Integer usedCount;
        private Integer remainingQuota;
        private Short usageLimitPerUser;
        private Integer userRemainingUses;
        private Instant startAt;
        private Instant endAt;
        private Boolean isActive;
    }

    @Data
    public static class PreviewVoucherRequest {
        @NotBlank(message = "Vui lòng nhập mã ưu đãi")
        private String code;

        @NotNull(message = "Tạm tính đơn hàng là bắt buộc")
        @DecimalMin(value = "0.0")
        private BigDecimal subtotalAmount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class VoucherPreviewResultDto {
        private Long voucherId;
        private String code;
        private String name;
        private String discountType;
        private BigDecimal discountValue;
        private BigDecimal maxDiscountAmount;
        private BigDecimal minOrderAmount;
        private BigDecimal appliedDiscountAmount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FlashSaleItemDto {
        private Long id;
        private Long campaignId;
        private Long skuId;
        private String skuCode;
        private String skuName;
        private Long productId;
        private String productSlug;
        private String productName;
        private String brandName;
        private String thumbnailUrl;
        private BigDecimal listPrice;
        private BigDecimal regularSalePrice;
        private BigDecimal flashSalePrice;
        private Integer discountPercent;
        private Integer quotaQuantity;
        private Integer soldQuantity;
        private Integer remainingQuantity;
        private Short maxPerCustomer;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FlashSaleCampaignDto {
        private Long id;
        private String name;
        private String bannerUrl;
        private Instant startAt;
        private Instant endAt;
        private Instant serverNow;
        private String status;
        private List<FlashSaleItemDto> items;
    }

    @Data
    public static class UpsertVoucherRequest {
        @NotBlank(message = "Mã voucher không được để trống")
        @Size(min = 3, max = 50)
        private String code;

        @NotBlank(message = "Tên chương trình không được để trống")
        @Size(max = 200)
        private String name;

        private String description;

        @NotBlank(message = "Loại giảm giá là bắt buộc (PERCENTAGE | FIXED_AMOUNT)")
        private String discountType;

        @NotNull(message = "Giá trị giảm phải lớn hơn 0")
        @DecimalMin(value = "0.01")
        private BigDecimal discountValue;

        private BigDecimal maxDiscountAmount;

        @DecimalMin(value = "0.0")
        private BigDecimal minOrderAmount = BigDecimal.ZERO;

        @Min(value = 1, message = "Tổng số lượt sử dụng tối thiểu là 1")
        private int totalQuota = 100;

        @Min(value = 1, message = "Giới hạn lượt mỗi khách tối thiểu là 1")
        private short usageLimitPerUser = 1;

        @NotNull(message = "Thời gian bắt đầu là bắt buộc")
        private Instant startAt;

        @NotNull(message = "Thời gian kết thúc là bắt buộc")
        private Instant endAt;

        private Boolean isActive = true;
    }

    @Data
    public static class UpsertFlashSaleItemInput {
        @NotNull
        private Long skuId;

        @NotNull
        @DecimalMin(value = "1000")
        private BigDecimal flashSalePrice;

        @Min(1)
        private int quotaQuantity = 10;

        @Min(1)
        private short maxPerCustomer = 1;
    }

    @Data
    public static class UpsertFlashSaleCampaignRequest {
        @NotBlank(message = "Tên chiến dịch Flash Sale không được để trống")
        @Size(max = 200)
        private String name;

        private String bannerUrl;

        @NotNull(message = "Thời điểm bắt đầu là bắt buộc")
        private Instant startAt;

        @NotNull(message = "Thời điểm kết thúc là bắt buộc")
        private Instant endAt;

        private String status = "ACTIVE";

        @NotEmpty(message = "Chiến dịch phải có ít nhất 1 biến thể SKU tham gia")
        private List<UpsertFlashSaleItemInput> items;
    }

    public record AllocatedFlashPrice(Long flashSaleItemId, BigDecimal effectiveUnitPrice) {}

    public record AppliedVoucherResult(Long voucherId, String voucherCode, BigDecimal discountAmount) {}

    // =========================================================================
    // PUBLIC & CUSTOMER ENDPOINTS
    // =========================================================================

    @Transactional(readOnly = true)
    public List<FlashSaleCampaignDto> getLiveFlashSales() {
        Instant now = Instant.now();
        List<FlashSaleCampaign> campaigns = flashSaleCampaignRepository.findCurrentlyLiveCampaigns(now);
        if (campaigns.isEmpty()) {
            return List.of();
        }
        return campaigns.stream().map(c -> mapCampaignToDto(c, now)).toList();
    }

    @Transactional(readOnly = true)
    public List<VoucherPublicDto> getAvailableVouchers(User optionalUser) {
        Instant now = Instant.now();
        return voucherRepository.findAvailableVouchers(now).stream()
                .map(v -> mapVoucherToDto(v, optionalUser != null ? optionalUser.getId() : null))
                .filter(dto -> dto.getUserRemainingUses() == null || dto.getUserRemainingUses() > 0)
                .toList();
    }

    @Transactional(readOnly = true)
    public VoucherPreviewResultDto previewVoucher(User currentUser, PreviewVoucherRequest req) {
        storeScopeGuard.requireAuthenticated(currentUser);
        String cleanCode = req.getCode().trim().toUpperCase(Locale.ROOT);
        Voucher v = voucherRepository.findByCodeIgnoreCase(cleanCode)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "VOUCHER_NOT_FOUND",
                        "Mã ưu đãi '" + cleanCode + "' không tồn tại."));

        BigDecimal discount = validateAndCalculateVoucherDiscount(v, currentUser.getId(), req.getSubtotalAmount(), Instant.now());
        return VoucherPreviewResultDto.builder()
                .voucherId(v.getId())
                .code(v.getCode())
                .name(v.getName())
                .discountType(v.getDiscountType())
                .discountValue(v.getDiscountValue())
                .maxDiscountAmount(v.getMaxDiscountAmount())
                .minOrderAmount(v.getMinOrderAmount())
                .appliedDiscountAmount(discount)
                .build();
    }

    // =========================================================================
    // TRANSACTIONAL CONCURRENCY-SAFE ORDER HOOKS (PESSIMISTIC LOCK)
    // =========================================================================

    /**
     * CN 40 Bước 5: Kiểm tra & trừ suất bán Flash Sale dưới khóa dòng Pessimistic Lock.
     * - Nếu SKU đang nằm trong Flash Sale còn suất và khách chưa vượt max_per_customer -> áp giá Flash Sale & tăng sold_quantity.
     * - Nếu khách đặt số lượng lớn hơn max_per_customer của SKU Flash Sale -> chặn báo lỗi rõ ràng để khách điều chỉnh số lượng.
     * - Nếu Flash Sale vừa hết suất -> trả về giá bán thường (hoặc chặn nếu enforceFlashPrice = true).
     */
    @Transactional
    public AllocatedFlashPrice tryConsumeFlashSaleForSku(
            Long userId,
            ProductSku sku,
            int quantity,
            Instant now
    ) {
        List<FlashSaleItem> lockedItems = flashSaleItemRepository.findActiveFlashItemsForSkuForUpdate(sku.getId(), now);
        if (lockedItems.isEmpty()) {
            return new AllocatedFlashPrice(null, sku.getSalePrice());
        }

        FlashSaleItem flashItem = lockedItems.get(0);
        if (flashItem.getFlashSalePrice().compareTo(sku.getSalePrice()) >= 0) {
            return new AllocatedFlashPrice(null, sku.getSalePrice());
        }

        int remainingQuota = flashItem.getQuotaQuantity() - flashItem.getSoldQuantity();
        if (remainingQuota <= 0) {
            return new AllocatedFlashPrice(null, sku.getSalePrice());
        }

        long alreadyBoughtByUser = userId != null
                ? Optional.ofNullable(orderItemRepository.sumCustomerFlashSalePurchasedQty(userId, flashItem.getId())).orElse(0L)
                : 0L;
        int allowedForCustomer = flashItem.getMaxPerCustomer() - (int) alreadyBoughtByUser;

        if (allowedForCustomer <= 0) {
            throw new AppException(HttpStatus.CONFLICT, "FLASH_SALE_USER_LIMIT_EXCEEDED",
                    "Bạn đã mua hết giới hạn ưu đãi Giờ vàng (" + flashItem.getMaxPerCustomer()
                            + " sản phẩm/khách) đối với '" + sku.getProduct().getName() + "'.");
        }
        if (quantity > allowedForCustomer) {
            throw new AppException(HttpStatus.CONFLICT, "FLASH_SALE_USER_LIMIT_EXCEEDED",
                    "Sản phẩm ưu đãi Giờ vàng '" + sku.getProduct().getName()
                            + "' giới hạn tối đa " + flashItem.getMaxPerCustomer()
                            + " sản phẩm mỗi khách hàng (bạn còn được mua " + allowedForCustomer + " sản phẩm giá ưu đãi).");
        }
        if (quantity > remainingQuota) {
            throw new AppException(HttpStatus.CONFLICT, "FLASH_SALE_QUOTA_EXHAUSTED",
                    "Rất tiếc, chương trình Giờ vàng của '" + sku.getProduct().getName()
                            + "' chỉ còn " + remainingQuota + " suất ưu đãi cuối cùng.");
        }

        flashItem.setSoldQuantity(flashItem.getSoldQuantity() + quantity);
        flashSaleItemRepository.save(flashItem);

        return new AllocatedFlashPrice(flashItem.getId(), flashItem.getFlashSalePrice());
    }

    /**
     * CN 40 Bước 4-5: Khóa dòng Pessimistic Lock trên Voucher, kiểm tra điều kiện & hạn mức rồi trừ used_count (+1).
     */
    @Transactional
    public AppliedVoucherResult consumeVoucherForOrder(
            Long userId,
            String voucherCode,
            BigDecimal eligibleSubtotal,
            Instant now
    ) {
        if (voucherCode == null || voucherCode.isBlank()) {
            return new AppliedVoucherResult(null, null, BigDecimal.ZERO);
        }
        String cleanCode = voucherCode.trim().toUpperCase(Locale.ROOT);
        Voucher lockedVoucher = voucherRepository.findByCodeForUpdate(cleanCode)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "VOUCHER_NOT_FOUND",
                        "Mã ưu đãi '" + cleanCode + "' không tồn tại."));

        BigDecimal discount = validateAndCalculateVoucherDiscount(lockedVoucher, userId, eligibleSubtotal, now);

        lockedVoucher.setUsedCount(lockedVoucher.getUsedCount() + 1);
        voucherRepository.save(lockedVoucher);

        return new AppliedVoucherResult(lockedVoucher.getId(), lockedVoucher.getCode(), discount);
    }

    @Transactional
    public void recordVoucherUsage(Long voucherId, Long userId, Long orderId, BigDecimal discountAmount) {
        if (voucherId == null || userId == null || orderId == null || discountAmount == null) {
            return;
        }
        if (discountAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        voucherUsageRepository.save(VoucherUsage.builder()
                .voucherId(voucherId)
                .userId(userId)
                .orderId(orderId)
                .discountAmount(discountAmount)
                .status("APPLIED")
                .build());
    }

    /**
     * CN 40 Bước 6: Phục hồi lượt sử dụng Voucher và suất bán Flash Sale khi đơn hàng bị hủy (Idempotent).
     */
    @Transactional
    public void restorePromotionsOnOrderCancel(Order cancelledOrder, List<OrderItem> orderItems) {
        // 1. Hoàn suất bán Flash Sale trên các dòng sản phẩm thực tế (không hoàn trùng trên đơn cha Split Parent)
        if (!Boolean.TRUE.equals(cancelledOrder.getIsSplitParent()) && orderItems != null) {
            for (OrderItem oi : orderItems) {
                if (oi.getFlashSaleItemId() != null) {
                    flashSaleItemRepository.findByIdForUpdate(oi.getFlashSaleItemId()).ifPresent(fi -> {
                        int nextSold = Math.max(0, fi.getSoldQuantity() - oi.getQuantity());
                        fi.setSoldQuantity(nextSold);
                        flashSaleItemRepository.save(fi);
                    });
                }
            }
        }

        // 2. Hoàn lượt sử dụng Voucher (chỉ hoàn khi bản ghi voucher_usages của đơn đó đang ở trạng thái APPLIED)
        voucherUsageRepository.findByOrderIdAndStatus(cancelledOrder.getId(), "APPLIED").ifPresent(usage -> {
            usage.setStatus("RESTORED");
            usage.setRestoredAt(Instant.now());
            voucherUsageRepository.save(usage);

            voucherRepository.findByIdForUpdate(usage.getVoucherId()).ifPresent(v -> {
                v.setUsedCount(Math.max(0, v.getUsedCount() - 1));
                voucherRepository.save(v);
            });
        });
    }

    // =========================================================================
    // ADMIN MANAGEMENT ENDPOINTS (CN 40)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<VoucherPublicDto> getAllVouchersAdmin(User admin) {
        storeScopeGuard.requireAdmin(admin);
        return voucherRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
                .map(v -> mapVoucherToDto(v, null))
                .toList();
    }

    @Transactional
    public VoucherPublicDto createVoucherAdmin(User admin, UpsertVoucherRequest req) {
        storeScopeGuard.requireAdmin(admin);
        validateVoucherPayload(req);
        String code = req.getCode().trim().toUpperCase(Locale.ROOT);
        if (voucherRepository.existsByCodeIgnoreCase(code)) {
            throw new AppException(HttpStatus.CONFLICT, "VOUCHER_CODE_EXISTS",
                    "Mã ưu đãi '" + code + "' đã tồn tại trên hệ thống.");
        }

        Voucher saved = voucherRepository.save(Voucher.builder()
                .code(code)
                .name(req.getName().trim())
                .description(req.getDescription())
                .discountType(req.getDiscountType().trim().toUpperCase(Locale.ROOT))
                .discountValue(req.getDiscountValue())
                .maxDiscountAmount(req.getMaxDiscountAmount())
                .minOrderAmount(req.getMinOrderAmount() != null ? req.getMinOrderAmount() : BigDecimal.ZERO)
                .totalQuota(req.getTotalQuota())
                .usedCount(0)
                .usageLimitPerUser(req.getUsageLimitPerUser())
                .startAt(req.getStartAt())
                .endAt(req.getEndAt())
                .isActive(req.getIsActive() != null ? req.getIsActive() : true)
                .build());
        return mapVoucherToDto(saved, null);
    }

    @Transactional
    public VoucherPublicDto updateVoucherAdmin(User admin, Long id, UpsertVoucherRequest req) {
        storeScopeGuard.requireAdmin(admin);
        validateVoucherPayload(req);
        Voucher v = voucherRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy mã ưu đãi #" + id));

        if (req.getTotalQuota() < v.getUsedCount()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "QUOTA_BELOW_USED",
                    "Tổng hạn mức mới (" + req.getTotalQuota() + ") không được nhỏ hơn số lượt đã dùng (" + v.getUsedCount() + ").");
        }

        String nextCode = req.getCode().trim().toUpperCase(Locale.ROOT);
        if (!v.getCode().equalsIgnoreCase(nextCode) && voucherRepository.existsByCodeIgnoreCase(nextCode)) {
            throw new AppException(HttpStatus.CONFLICT, "VOUCHER_CODE_EXISTS", "Mã ưu đãi '" + nextCode + "' đã tồn tại.");
        }

        v.setCode(nextCode);
        v.setName(req.getName().trim());
        v.setDescription(req.getDescription());
        v.setDiscountType(req.getDiscountType().trim().toUpperCase(Locale.ROOT));
        v.setDiscountValue(req.getDiscountValue());
        v.setMaxDiscountAmount(req.getMaxDiscountAmount());
        v.setMinOrderAmount(req.getMinOrderAmount() != null ? req.getMinOrderAmount() : BigDecimal.ZERO);
        v.setTotalQuota(req.getTotalQuota());
        v.setUsageLimitPerUser(req.getUsageLimitPerUser());
        v.setStartAt(req.getStartAt());
        v.setEndAt(req.getEndAt());
        if (req.getIsActive() != null) {
            v.setIsActive(req.getIsActive());
        }
        return mapVoucherToDto(voucherRepository.save(v), null);
    }

    @Transactional(readOnly = true)
    public List<FlashSaleCampaignDto> getAllFlashCampaignsAdmin(User admin) {
        storeScopeGuard.requireAdmin(admin);
        Instant now = Instant.now();
        return flashSaleCampaignRepository.findAllByOrderByStartAtDescIdDesc().stream()
                .map(c -> mapCampaignToDto(c, now))
                .toList();
    }

    @Transactional
    public FlashSaleCampaignDto createFlashCampaignAdmin(User admin, UpsertFlashSaleCampaignRequest req) {
        storeScopeGuard.requireAdmin(admin);
        validateFlashCampaignPayload(req);

        FlashSaleCampaign campaign = flashSaleCampaignRepository.save(FlashSaleCampaign.builder()
                .name(req.getName().trim())
                .bannerUrl(req.getBannerUrl())
                .startAt(req.getStartAt())
                .endAt(req.getEndAt())
                .status(normalizeFlashStatus(req.getStatus()))
                .build());

        syncFlashCampaignItems(campaign, req.getItems());
        return mapCampaignToDto(campaign, Instant.now());
    }

    @Transactional
    public FlashSaleCampaignDto updateFlashCampaignAdmin(User admin, Long campaignId, UpsertFlashSaleCampaignRequest req) {
        storeScopeGuard.requireAdmin(admin);
        validateFlashCampaignPayload(req);
        FlashSaleCampaign campaign = flashSaleCampaignRepository.findById(campaignId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy chiến dịch Flash Sale #" + campaignId));

        campaign.setName(req.getName().trim());
        campaign.setBannerUrl(req.getBannerUrl());
        campaign.setStartAt(req.getStartAt());
        campaign.setEndAt(req.getEndAt());
        campaign.setStatus(normalizeFlashStatus(req.getStatus()));
        flashSaleCampaignRepository.save(campaign);

        syncFlashCampaignItems(campaign, req.getItems());
        return mapCampaignToDto(campaign, Instant.now());
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    private void syncFlashCampaignItems(FlashSaleCampaign campaign, List<UpsertFlashSaleItemInput> inputs) {
        List<FlashSaleItem> existingItems = flashSaleItemRepository.findByCampaignIdWithSku(campaign.getId());
        Map<Long, FlashSaleItem> existingBySku = existingItems.stream()
                .collect(Collectors.toMap(fi -> fi.getSku().getId(), fi -> fi));

        Set<Long> incomingSkuIds = inputs.stream().map(UpsertFlashSaleItemInput::getSkuId).collect(Collectors.toSet());
        for (FlashSaleItem oldItem : existingItems) {
            if (!incomingSkuIds.contains(oldItem.getSku().getId()) && oldItem.getSoldQuantity() == 0) {
                flashSaleItemRepository.delete(oldItem);
            }
        }

        Map<Long, ProductSku> skuMap = productSkuRepository.findByIdInWithProduct(incomingSkuIds)
                .stream()
                .collect(Collectors.toMap(ProductSku::getId, s -> s));

        for (UpsertFlashSaleItemInput in : inputs) {
            ProductSku sku = skuMap.get(in.getSkuId());
            if (sku == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy biến thể SKU #" + in.getSkuId());
            }
            if (in.getFlashSalePrice().compareTo(sku.getSalePrice()) >= 0) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_FLASH_PRICE",
                        "Giá Flash Sale của '" + sku.getSkuCode() + "' phải thấp hơn giá bán thường (" + sku.getSalePrice().toPlainString() + "đ).");
            }

            FlashSaleItem existing = existingBySku.get(sku.getId());
            if (existing != null) {
                if (in.getQuotaQuantity() < existing.getSoldQuantity()) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "QUOTA_BELOW_SOLD",
                            "Hạn mức suất bán của " + sku.getSkuCode() + " không được thấp hơn số lượng đã bán (" + existing.getSoldQuantity() + ").");
                }
                existing.setFlashSalePrice(in.getFlashSalePrice());
                existing.setQuotaQuantity(in.getQuotaQuantity());
                existing.setMaxPerCustomer(in.getMaxPerCustomer());
                flashSaleItemRepository.save(existing);
            } else {
                flashSaleItemRepository.save(FlashSaleItem.builder()
                        .campaign(campaign)
                        .sku(sku)
                        .flashSalePrice(in.getFlashSalePrice())
                        .quotaQuantity(in.getQuotaQuantity())
                        .soldQuantity(0)
                        .maxPerCustomer(in.getMaxPerCustomer())
                        .build());
            }
        }
    }

    private BigDecimal validateAndCalculateVoucherDiscount(Voucher v, Long userId, BigDecimal subtotal, Instant now) {
        if (!Boolean.TRUE.equals(v.getIsActive())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "VOUCHER_INACTIVE",
                    "Mã ưu đãi '" + v.getCode() + "' hiện đang tạm ngừng áp dụng.");
        }
        if (now.isBefore(v.getStartAt())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "VOUCHER_NOT_STARTED",
                    "Mã ưu đãi '" + v.getCode() + "' chưa đến thời gian mở hiệu lực.");
        }
        if (!now.isBefore(v.getEndAt())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "VOUCHER_EXPIRED",
                    "Mã ưu đãi '" + v.getCode() + "' đã hết thời hạn sử dụng.");
        }
        if (v.getUsedCount() >= v.getTotalQuota()) {
            throw new AppException(HttpStatus.CONFLICT, "VOUCHER_QUOTA_EXHAUSTED",
                    "Mã ưu đãi '" + v.getCode() + "' đã hết lượt sử dụng.");
        }
        if (subtotal.compareTo(v.getMinOrderAmount()) < 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "VOUCHER_MIN_ORDER_NOT_MET",
                    "Đơn hàng chưa đạt giá trị tối thiểu " + v.getMinOrderAmount().setScale(0, RoundingMode.HALF_UP).toPlainString()
                            + "đ để áp dụng mã '" + v.getCode() + "'.");
        }
        if (userId != null) {
            long usedByUser = voucherUsageRepository.countByVoucherIdAndUserIdAndStatus(v.getId(), userId, "APPLIED");
            if (usedByUser >= v.getUsageLimitPerUser()) {
                throw new AppException(HttpStatus.CONFLICT, "VOUCHER_USER_LIMIT_EXCEEDED",
                        "Tài khoản của bạn đã sử dụng hết lượt cho phép (" + v.getUsageLimitPerUser() + " lần) đối với mã '" + v.getCode() + "'.");
            }
        }

        BigDecimal rawDiscount;
        if ("PERCENTAGE".equalsIgnoreCase(v.getDiscountType())) {
            rawDiscount = subtotal.multiply(v.getDiscountValue())
                    .divide(new BigDecimal("100"), 0, RoundingMode.HALF_UP);
            if (v.getMaxDiscountAmount() != null && v.getMaxDiscountAmount().compareTo(BigDecimal.ZERO) > 0
                    && rawDiscount.compareTo(v.getMaxDiscountAmount()) > 0) {
                rawDiscount = v.getMaxDiscountAmount();
            }
        } else {
            rawDiscount = v.getDiscountValue();
        }

        return rawDiscount.min(subtotal).setScale(2, RoundingMode.HALF_UP);
    }

    private void validateVoucherPayload(UpsertVoucherRequest req) {
        if (!req.getEndAt().isAfter(req.getStartAt())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_VOUCHER_TIME",
                    "Thời gian kết thúc mã ưu đãi phải sau thời gian bắt đầu.");
        }
        String type = req.getDiscountType().trim().toUpperCase(Locale.ROOT);
        if (!"PERCENTAGE".equals(type) && !"FIXED_AMOUNT".equals(type)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_DISCOUNT_TYPE",
                    "Loại giảm giá chỉ hỗ trợ PERCENTAGE hoặc FIXED_AMOUNT.");
        }
        if ("PERCENTAGE".equals(type) && req.getDiscountValue().compareTo(new BigDecimal("100")) > 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_PERCENTAGE",
                    "Tỷ lệ giảm phần trăm không được vượt quá 100%.");
        }
    }

    private void validateFlashCampaignPayload(UpsertFlashSaleCampaignRequest req) {
        if (!req.getEndAt().isAfter(req.getStartAt())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_FLASH_TIME",
                    "Thời điểm kết thúc chiến dịch Flash Sale phải sau thời điểm bắt đầu.");
        }
    }

    private String normalizeFlashStatus(String raw) {
        if (raw == null || raw.isBlank()) return "ACTIVE";
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("SCHEDULED", "ACTIVE", "ENDED", "CANCELLED").contains(upper)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Trạng thái chiến dịch không hợp lệ.");
        }
        return upper;
    }

    private VoucherPublicDto mapVoucherToDto(Voucher v, Long userId) {
        Integer userRem = null;
        if (userId != null) {
            long used = voucherUsageRepository.countByVoucherIdAndUserIdAndStatus(v.getId(), userId, "APPLIED");
            userRem = Math.max(0, v.getUsageLimitPerUser() - (int) used);
        }
        return VoucherPublicDto.builder()
                .id(v.getId())
                .code(v.getCode())
                .name(v.getName())
                .description(v.getDescription())
                .discountType(v.getDiscountType())
                .discountValue(v.getDiscountValue())
                .maxDiscountAmount(v.getMaxDiscountAmount())
                .minOrderAmount(v.getMinOrderAmount())
                .totalQuota(v.getTotalQuota())
                .usedCount(v.getUsedCount())
                .remainingQuota(Math.max(0, v.getTotalQuota() - v.getUsedCount()))
                .usageLimitPerUser(v.getUsageLimitPerUser())
                .userRemainingUses(userRem)
                .startAt(v.getStartAt())
                .endAt(v.getEndAt())
                .isActive(v.getIsActive())
                .build();
    }

    private FlashSaleCampaignDto mapCampaignToDto(FlashSaleCampaign c, Instant now) {
        List<FlashSaleItemDto> itemDtos = flashSaleItemRepository.findByCampaignIdWithSku(c.getId()).stream()
                .map(fi -> {
                    ProductSku sku = fi.getSku();
                    Product prod = sku.getProduct();
                    BigDecimal baseRef = sku.getListPrice().compareTo(sku.getSalePrice()) > 0
                            ? sku.getListPrice()
                            : sku.getSalePrice();
                    int discPct = 0;
                    if (baseRef.compareTo(BigDecimal.ZERO) > 0 && baseRef.compareTo(fi.getFlashSalePrice()) > 0) {
                        discPct = baseRef.subtract(fi.getFlashSalePrice())
                                .multiply(new BigDecimal("100"))
                                .divide(baseRef, 0, RoundingMode.HALF_UP)
                                .intValue();
                    }
                    return FlashSaleItemDto.builder()
                            .id(fi.getId())
                            .campaignId(c.getId())
                            .skuId(sku.getId())
                            .skuCode(sku.getSkuCode())
                            .skuName(sku.getName())
                            .productId(prod.getId())
                            .productSlug(prod.getSlug())
                            .productName(prod.getName())
                            .brandName(prod.getBrand().getName())
                            .thumbnailUrl(sku.getThumbnailUrl() != null ? sku.getThumbnailUrl() : prod.getThumbnailUrl())
                            .listPrice(sku.getListPrice())
                            .regularSalePrice(sku.getSalePrice())
                            .flashSalePrice(fi.getFlashSalePrice())
                            .discountPercent(discPct)
                            .quotaQuantity(fi.getQuotaQuantity())
                            .soldQuantity(fi.getSoldQuantity())
                            .remainingQuantity(Math.max(0, fi.getQuotaQuantity() - fi.getSoldQuantity()))
                            .maxPerCustomer(fi.getMaxPerCustomer())
                            .build();
                })
                .toList();

        return FlashSaleCampaignDto.builder()
                .id(c.getId())
                .name(c.getName())
                .bannerUrl(c.getBannerUrl())
                .startAt(c.getStartAt())
                .endAt(c.getEndAt())
                .serverNow(now)
                .status(c.getStatus())
                .items(itemDtos)
                .build();
    }
}
