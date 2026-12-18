package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.security.StoreScopeGuard;
import com.mobileshop.backend.util.ImeiValidator;
import com.mobileshop.backend.util.PhoneNumberUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * CN 19, CN 42 & CN 43: Giao diện Bán lẻ Trực tiếp Tại Quầy (Mobile POS).
 * - Ngoại lệ tồn kho POS: Khóa dòng Pessimistic Lock, trừ trực tiếp vào quantity (-N),
 *   giữ nguyên hoàn toàn reserved_quantity của các đơn Online đang giữ chỗ.
 * - Tạo đơn IN_STORE_POS ở thẳng trạng thái COMPLETED & PAID, chuyển N mã IMEI sang SOLD & kích hoạt bảo hành ngay!
 * - Tích hợp đồng bộ hạng thẻ VIP Loyalty, tiêu điểm tại quầy (bắt buộc OTP 6 số khi >= 50 điểm),
 *   cộng điểm 1% & phát hành Hóa đơn Điện tử VAT tự động.
 */
@Service
@RequiredArgsConstructor
public class PosService {

    private final StoreRepository storeRepository;
    private final StoreInventoryRepository storeInventoryRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final ProductSkuRepository productSkuRepository;
    private final ProductSerialRepository productSerialRepository;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderItemSerialRepository orderItemSerialRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PromotionService promotionService;
    private final LoyaltyService loyaltyService;
    private final VatInvoiceService vatInvoiceService;
    private final OrderService orderService;
    private final SystemConfigService systemConfigService;
    private final StoreScopeGuard storeScopeGuard;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PosCatalogSkuDto {
        private Long skuId;
        private Long productId;
        private String productName;
        private String brandName;
        private String productType;
        private Boolean requiresSerial;
        private Short warrantyMonths;
        private String skuCode;
        private String barcode;
        private String skuName;
        private BigDecimal listPrice;
        private BigDecimal salePrice;
        private String thumbnailUrl;
        private Integer physicalQuantity;
        private Integer reservedQuantity;
        private Integer availableQuantity;
        private List<String> availableSampleImeis;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PosCustomerLookupDto {
        private Long userId;
        private String fullName;
        private String accountType;
        private String phoneNumber;
        private String email;
        private Integer loyaltyPoints;
        private String loyaltyTierCode;
        private String loyaltyTierName;
        private BigDecimal tierDiscountPercent;
        private Integer otpThresholdPoints;
    }

    @Data
    public static class PosOrderItemRequest {
        @NotNull(message = "skuId là bắt buộc")
        private Long skuId;

        @Min(value = 1, message = "Số lượng mua tối thiểu là 1")
        private int quantity;

        private List<String> imeis;
    }

    @Data
    public static class CreatePosOrderRequest {
        private Long storeId;

        private String customerIdentifier;

        @NotBlank(message = "Tên khách hàng mua tại quầy không được để trống")
        @Size(min = 2, max = 150)
        private String customerName;

        @NotBlank(message = "Số điện thoại khách mua tại quầy không được để trống")
        private String customerPhone;

        private String customerEmail;

        @NotBlank(message = "Phương thức thanh toán POS là bắt buộc (CASH | VIETQR)")
        private String paymentMethod;

        // Mã ưu đãi Voucher & Tiêu điểm thành viên tại quầy (CN 40, CN 43)
        private String voucherCode;
        private Integer loyaltyPointsToRedeem = 0;
        private String loyaltyOtpCode;

        // Xuất Hóa đơn điện tử VAT cho doanh nghiệp tại quầy (CN 42)
        private Boolean requiresVatInvoice = false;
        @Valid
        private VatInvoiceService.VatInvoiceRequestInput vatInvoiceInfo;

        @NotEmpty(message = "Đơn hàng POS phải có ít nhất 1 sản phẩm")
        private List<PosOrderItemRequest> items;

        @Size(max = 255)
        private String note;
    }

    @Transactional(readOnly = true)
    public List<PosCatalogSkuDto> getPosCatalog(User actor, Long requestedStoreId, String keyword) {
        Long storeId = storeScopeGuard.requireTargetStoreId(actor, requestedStoreId);
        List<StoreInventory> inventories = storeInventoryRepository.findAllActiveByStoreId(storeId);
        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";

        return inventories.stream()
                .filter(inv -> {
                    int avail = inv.getAvailableQuantity();
                    if (avail <= 0) return false;
                    if (kw.isEmpty()) return true;
                    ProductSku sku = inv.getSku();
                    Product prod = sku.getProduct();
                    return sku.getSkuCode().toLowerCase(Locale.ROOT).contains(kw)
                            || (sku.getBarcode() != null && sku.getBarcode().toLowerCase(Locale.ROOT).contains(kw))
                            || sku.getName().toLowerCase(Locale.ROOT).contains(kw)
                            || prod.getName().toLowerCase(Locale.ROOT).contains(kw);
                })
                .map(inv -> {
                    ProductSku sku = inv.getSku();
                    Product prod = sku.getProduct();
                    List<String> sampleImeis = Boolean.TRUE.equals(prod.getRequiresSerial())
                            ? productSerialRepository.findAvailableSerialsByStoreAndSku(storeId, sku.getId())
                                .stream()
                                .map(ProductSerial::getSerialNumber)
                                .toList()
                            : List.of();
                    int avail = inv.getAvailableQuantity();
                    return PosCatalogSkuDto.builder()
                            .skuId(sku.getId())
                            .productId(prod.getId())
                            .productName(prod.getName())
                            .brandName(prod.getBrand().getName())
                            .productType(prod.getProductType())
                            .requiresSerial(prod.getRequiresSerial())
                            .warrantyMonths(prod.getWarrantyMonths())
                            .skuCode(sku.getSkuCode())
                            .barcode(sku.getBarcode())
                            .skuName(sku.getName())
                            .listPrice(sku.getListPrice())
                            .salePrice(sku.getSalePrice())
                            .thumbnailUrl(sku.getThumbnailUrl() != null ? sku.getThumbnailUrl() : prod.getThumbnailUrl())
                            .physicalQuantity(inv.getQuantity())
                            .reservedQuantity(inv.getReservedQuantity())
                            .availableQuantity(avail)
                            .availableSampleImeis(sampleImeis)
                            .build();
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<PosCustomerLookupDto> lookupCustomerAtCounter(User actor, String identifier) {
        storeScopeGuard.requireStaffOrAdmin(actor);
        if (identifier == null || identifier.isBlank()) {
            return Optional.empty();
        }
        String clean = identifier.trim();
        Optional<User> foundOpt = clean.contains("@")
                ? userRepository.findByEmailIgnoreCase(clean)
                : userRepository.findByPhoneNumber(clean);

        return foundOpt
                .filter(u -> u.getRole() == Role.CUSTOMER)
                .map(u -> {
                    LoyaltyService.LoyaltySummaryDto summary = loyaltyService.buildSummaryForUser(u);
                    LoyaltyTier tier = summary.getCurrentTier();
                    return PosCustomerLookupDto.builder()
                            .userId(u.getId())
                            .fullName(u.getFullName())
                            .accountType(summary.getAccountType())
                            .phoneNumber(u.getPhoneNumber())
                            .email(u.getEmail())
                            .loyaltyPoints(u.getLoyaltyPoints())
                            .loyaltyTierCode(tier != null ? tier.getTierCode() : "STANDARD")
                            .loyaltyTierName(tier != null ? tier.getName() : "Thành viên Chuẩn")
                            .tierDiscountPercent(tier != null ? tier.getTierDiscountPercent() : BigDecimal.ZERO)
                            .otpThresholdPoints(summary.getOtpThresholdPoints())
                            .build();
                });
    }

    @Transactional(readOnly = true)
    public Map<String, Object> validatePosImei(User actor, Long requestedStoreId, Long skuId, String imei) {
        Long storeId = storeScopeGuard.requireTargetStoreId(actor, requestedStoreId);
        String clean = imei != null ? imei.trim() : "";
        if (!ImeiValidator.is15Digits(clean)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_FORMAT",
                    "Mã IMEI '" + clean + "' không đúng 15 chữ số.");
        }

        ProductSerial ps = productSerialRepository.findBySerialNumberWithSkuAndProduct(clean)
                .orElseThrow(() -> {
                    if (!ImeiValidator.isValidLuhn15(clean)) {
                        return new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_LUHN",
                                "Mã IMEI '" + clean + "' không thỏa thuật toán Luhn 15 số.");
                    }
                    return new AppException(HttpStatus.NOT_FOUND, "SERIAL_NOT_FOUND",
                            "Mã IMEI '" + clean + "' không tồn tại trong kho hệ thống.");
                });

        if (skuId != null && !ps.getSku().getId().equals(skuId)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "SERIAL_SKU_MISMATCH",
                    "Mã IMEI '" + clean + "' thuộc về SKU " + ps.getSku().getSkuCode() + ", không khớp với SKU đang chọn.");
        }
        if (!"IN_STOCK".equals(ps.getStatus()) || !storeId.equals(ps.getCurrentStoreId())) {
            throw new AppException(HttpStatus.CONFLICT, "SERIAL_NOT_IN_STORE_STOCK",
                    "Mã IMEI '" + clean + "' không ở trạng thái IN_STOCK tại chi nhánh này.");
        }

        return Map.of(
                "valid", true,
                "serialNumber", ps.getSerialNumber(),
                "skuId", ps.getSku().getId(),
                "skuCode", ps.getSku().getSkuCode(),
                "skuName", ps.getSku().getName()
        );
    }

    @Transactional
    public OrderService.OrderDetailDto createPosOrder(User actor, CreatePosOrderRequest req) {
        Long storeId = storeScopeGuard.requireTargetStoreId(actor, req.getStoreId());
        Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy chi nhánh #" + storeId));

        String paymentMethod = req.getPaymentMethod().trim().toUpperCase(Locale.ROOT);
        if (!"CASH".equals(paymentMethod) && !"VIETQR".equals(paymentMethod)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_POS_PAYMENT_METHOD",
                    "Phương thức thanh toán tại quầy POS chỉ hỗ trợ Tiền mặt (CASH) hoặc Chuyển khoản SePay VietQR (VIETQR).");
        }
        String normalizedCustomerPhone = PhoneNumberUtils.normalizeVietnamMobile(req.getCustomerPhone());
        if (Boolean.TRUE.equals(req.getRequiresVatInvoice())) {
            vatInvoiceService.validateVatInput(req.getVatInvoiceInfo());
        }

        Map<Long, Integer> qtyBySku = new LinkedHashMap<>();
        Map<Long, List<String>> imeisBySku = new LinkedHashMap<>();
        Set<String> allScannedImeis = new LinkedHashSet<>();

        for (PosOrderItemRequest itemReq : req.getItems()) {
            if (itemReq.getSkuId() == null || itemReq.getQuantity() <= 0) {
                throw new AppException(HttpStatus.BAD_REQUEST, "Dữ liệu dòng sản phẩm POS không hợp lệ.");
            }
            qtyBySku.merge(itemReq.getSkuId(), itemReq.getQuantity(), Integer::sum);

            List<String> cleanedImeis = itemReq.getImeis() != null
                    ? itemReq.getImeis().stream()
                        .filter(Objects::nonNull)
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toList()
                    : List.of();

            for (String imei : cleanedImeis) {
                if (!allScannedImeis.add(imei)) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "DUPLICATE_IMEI_IN_POS_ORDER",
                            "Mã IMEI '" + imei + "' bị quét trùng lặp nhiều lần trong cùng đơn POS.");
                }
            }
            imeisBySku.computeIfAbsent(itemReq.getSkuId(), k -> new ArrayList<>()).addAll(cleanedImeis);
        }

        List<Long> sortedSkuIds = qtyBySku.keySet().stream().sorted().toList();
        Map<Long, ProductSku> skuMap = productSkuRepository.findByIdInWithProduct(sortedSkuIds)
                .stream()
                .collect(Collectors.toMap(ProductSku::getId, s -> s));
        if (skuMap.size() != sortedSkuIds.size()) {
            throw new AppException(HttpStatus.NOT_FOUND, "Có biến thể SKU không tồn tại.");
        }

        for (Long skuId : sortedSkuIds) {
            ProductSku sku = skuMap.get(skuId);
            int qty = qtyBySku.get(skuId);
            List<String> scannedForSku = imeisBySku.getOrDefault(skuId, List.of());

            if (Boolean.TRUE.equals(sku.getProduct().getRequiresSerial())) {
                if (scannedForSku.size() != qty) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "POS_INCOMPLETE_IMEI_SCAN",
                            "Sản phẩm '" + sku.getProduct().getName() + " (" + sku.getName()
                                    + ")' yêu cầu quét đủ " + qty + " mã IMEI khác nhau (hiện nhận " + scannedForSku.size() + " mã).");
                }
                for (String imei : scannedForSku) {
                    if (!ImeiValidator.is15Digits(imei)) {
                        throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_FORMAT",
                                "Mã IMEI '" + imei + "' phải gồm đúng 15 chữ số.");
                    }
                }
            } else if (!scannedForSku.isEmpty()) {
                throw new AppException(HttpStatus.BAD_REQUEST, "ACCESSORY_NO_IMEI",
                        "Sản phẩm '" + sku.getName() + "' không quản lý theo mã IMEI.");
            }
        }

        Map<String, ProductSerial> lockedSerialByImei = new HashMap<>();
        if (!allScannedImeis.isEmpty()) {
            List<ProductSerial> lockedSerials = productSerialRepository.findBySerialNumberInForUpdate(allScannedImeis);
            for (ProductSerial ps : lockedSerials) {
                lockedSerialByImei.put(ps.getSerialNumber(), ps);
            }

            for (Long skuId : sortedSkuIds) {
                List<String> scannedForSku = imeisBySku.getOrDefault(skuId, List.of());
                for (String imei : scannedForSku) {
                    ProductSerial ps = lockedSerialByImei.get(imei);
                    if (ps == null) {
                        if (!ImeiValidator.isValidLuhn15(imei)) {
                            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_LUHN",
                                    "Mã IMEI '" + imei + "' không đúng chuẩn 15 chữ số.");
                        }
                        throw new AppException(HttpStatus.NOT_FOUND, "SERIAL_NOT_FOUND",
                                "Mã IMEI '" + imei + "' không tồn tại trong kho hệ thống.");
                    }
                    if (!ps.getSku().getId().equals(skuId)) {
                        throw new AppException(HttpStatus.BAD_REQUEST, "SERIAL_SKU_MISMATCH",
                                "Mã IMEI '" + imei + "' không thuộc phiên bản " + skuMap.get(skuId).getSkuCode() + ".");
                    }
                    if (!"IN_STOCK".equals(ps.getStatus()) || !storeId.equals(ps.getCurrentStoreId())) {
                        throw new AppException(HttpStatus.CONFLICT, "SERIAL_NOT_AVAILABLE_AT_STORE",
                                "Mã IMEI '" + imei + "' hiện không có sẵn trong kho tại " + store.getName() + ".");
                    }
                }
            }
        }

        // CN 19 Bước 7: Trừ trực tiếp quantity (-N), giữ nguyên hoàn toàn reserved_quantity!
        Map<Long, StoreInventory> lockedInvMap = storeInventoryRepository
                .findByStoreIdAndSkuIdInForUpdate(storeId, sortedSkuIds)
                .stream()
                .collect(Collectors.toMap(si -> si.getSku().getId(), si -> si));

        for (Long skuId : sortedSkuIds) {
            StoreInventory inv = lockedInvMap.get(skuId);
            int reqQty = qtyBySku.get(skuId);
            int availNow = inv != null ? inv.getAvailableQuantity() : 0;
            if (inv == null || availNow < reqQty) {
                throw new AppException(HttpStatus.CONFLICT, "POS_INSUFFICIENT_AVAILABLE_STOCK",
                        "Tồn kho khả dụng tại quầy của '" + skuMap.get(skuId).getName() + "' không đủ (Cần " + reqQty + ", khả dụng " + Math.max(0, availNow) + ").");
            }
        }

        User matchedCustomer = resolvePosCustomer(req);
        Long linkedUserId = matchedCustomer != null ? matchedCustomer.getId() : null;

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal totalVat = BigDecimal.ZERO;
        for (Long skuId : sortedSkuIds) {
            ProductSku sku = skuMap.get(skuId);
            int qty = qtyBySku.get(skuId);
            BigDecimal lineTotal = sku.getSalePrice().multiply(BigDecimal.valueOf(qty));
            BigDecimal vatRate = sku.getProduct().getVatRate() != null ? sku.getProduct().getVatRate() : new BigDecimal("10.00");
            BigDecimal divisor = BigDecimal.ONE.add(vatRate.divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
            BigDecimal lineVat = lineTotal.subtract(lineTotal.divide(divisor, 2, RoundingMode.HALF_UP));
            subtotal = subtotal.add(lineTotal);
            totalVat = totalVat.add(lineVat);
        }

        Instant now = Instant.now();
        PromotionService.AppliedVoucherResult voucherRes = promotionService.consumeVoucherForOrder(
                linkedUserId, req.getVoucherCode(), subtotal, now);

        BigDecimal tierDiscount = loyaltyService.calculateTierDiscountAmount(matchedCustomer, subtotal);
        BigDecimal maxRedeem = subtotal.subtract(voucherRes.discountAmount()).subtract(tierDiscount).max(BigDecimal.ZERO);
        int requestedPts = req.getLoyaltyPointsToRedeem() != null ? req.getLoyaltyPointsToRedeem() : 0;
        if (requestedPts > 0 && linkedUserId == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "POS_CUSTOMER_REQUIRED_FOR_LOYALTY",
                    "Vui lòng định danh tài khoản thành viên của khách trước khi sử dụng điểm tích lũy.");
        }
        LoyaltyService.RedeemResult redeemRes = loyaltyService.redeemPointsForOrder(
                linkedUserId, requestedPts, req.getLoyaltyOtpCode(), maxRedeem);

        BigDecimal totalLoyaltyDiscount = tierDiscount.add(redeemRes.discountAmount());
        BigDecimal payableTotal = subtotal.subtract(voucherRes.discountAmount())
                .subtract(totalLoyaltyDiscount)
                .max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);

        String orderCode = orderService.generateUniqueOrderCode("POS");
        boolean isPendingVietQr = "VIETQR".equals(paymentMethod);
        Instant paymentExpiresAt = isPendingVietQr
                ? now.plusSeconds(systemConfigService.getInt("ONLINE_PAYMENT_TIMEOUT_MINUTES", 15) * 60L)
                : null;

        Order posOrder = orderRepository.save(Order.builder()
                .orderCode(orderCode)
                .isSplitParent(false)
                .orderChannel("IN_STORE_POS")
                .store(store)
                .userId(linkedUserId)
                .customerName(req.getCustomerName().trim())
                .customerPhone(normalizedCustomerPhone)
                .customerEmail(req.getCustomerEmail() != null && !req.getCustomerEmail().isBlank()
                        ? req.getCustomerEmail().trim()
                        : (matchedCustomer != null ? matchedCustomer.getEmail() : null))
                .processedByStaffId(actor.getId())
                .shippingStreetAddress("Nhận máy trực tiếp tại quầy: " + store.getAddress())
                .shippingLatitude(store.getLatitude())
                .shippingLongitude(store.getLongitude())
                .paymentMethod(paymentMethod)
                .actualPaymentMethod(isPendingVietQr ? null : paymentMethod)
                .paymentConfirmedByUserId(isPendingVietQr ? null : actor.getId())
                .paymentStatus(isPendingVietQr ? "UNPAID" : "PAID")
                .paymentExpiresAt(paymentExpiresAt)
                .paidAt(isPendingVietQr ? null : now)
                .orderStatus(isPendingVietQr ? "PENDING" : "COMPLETED")
                .completedAt(isPendingVietQr ? null : now)
                .subtotalAmount(subtotal)
                .shippingFee(BigDecimal.ZERO)
                .voucherId(voucherRes.voucherId())
                .voucherDiscountAmount(voucherRes.discountAmount())
                .loyaltyPointsRedeemed(redeemRes.redeemedPoints())
                .loyaltyDiscountAmount(totalLoyaltyDiscount)
                .totalVatAmount(totalVat)
                .totalAmount(payableTotal)
                .refundedAmount(BigDecimal.ZERO)
                .requiresVatInvoice(Boolean.TRUE.equals(req.getRequiresVatInvoice()))
                .note(req.getNote())
                .build());

        List<OrderItem> savedOrderItems = new ArrayList<>();
        for (Long skuId : sortedSkuIds) {
            ProductSku sku = skuMap.get(skuId);
            Product prod = sku.getProduct();
            int qty = qtyBySku.get(skuId);
            BigDecimal unitPrice = sku.getSalePrice();
            BigDecimal listPrice = sku.getListPrice().compareTo(unitPrice) > 0 ? sku.getListPrice() : unitPrice;
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(qty));
            BigDecimal vatRate = prod.getVatRate() != null ? prod.getVatRate() : new BigDecimal("10.00");
            BigDecimal divisor = BigDecimal.ONE.add(vatRate.divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
            BigDecimal lineVat = lineTotal.subtract(lineTotal.divide(divisor, 2, RoundingMode.HALF_UP));

            OrderItem savedItem = orderItemRepository.save(OrderItem.builder()
                    .orderId(posOrder.getId())
                    .sku(sku)
                    .productNameSnapshot(prod.getName())
                    .skuNameSnapshot(sku.getName())
                    .skuCodeSnapshot(sku.getSkuCode())
                    .variantAttributesSnapshot(sku.getVariantAttributes() != null
                            ? new HashMap<>(sku.getVariantAttributes())
                            : new HashMap<>())
                    .thumbnailUrlSnapshot(sku.getThumbnailUrl() != null ? sku.getThumbnailUrl() : prod.getThumbnailUrl())
                    .requiresSerial(prod.getRequiresSerial())
                    .quantity(qty)
                    .listPrice(listPrice)
                    .unitPrice(unitPrice)
                    .discountAmount(listPrice.subtract(unitPrice).max(BigDecimal.ZERO).multiply(BigDecimal.valueOf(qty)))
                    .vatRate(vatRate)
                    .vatAmount(lineVat)
                    .lineTotalAmount(lineTotal)
                    .build());
            savedOrderItems.add(savedItem);

            StoreInventory inv = lockedInvMap.get(skuId);
            List<String> scannedForSku = imeisBySku.getOrDefault(skuId, List.of());

            if (isPendingVietQr) {
                int nextReserved = inv.getReservedQuantity() + qty;
                inv.setReservedQuantity(nextReserved);
                storeInventoryRepository.save(inv);

                inventoryTransactionRepository.save(InventoryTransaction.builder()
                        .store(store)
                        .sku(sku)
                        .transactionType("ORDER_RESERVE")
                        .quantityChange(0)
                        .reservedChange(qty)
                        .transferHoldChange(0)
                        .quantityAfter(inv.getQuantity())
                        .reservedAfter(nextReserved)
                        .referenceType("ORDER")
                        .referenceId(posOrder.getId())
                        .performedByUserId(actor.getId())
                        .note("Giữ chỗ tồn kho chờ khách quét VietQR tại quầy POS " + orderCode)
                        .build());

                for (String imei : scannedForSku) {
                    ProductSerial ps = lockedSerialByImei.get(imei);
                    ps.setStatus("RESERVED_ORDER");
                    ps.setCurrentStoreId(storeId);
                    productSerialRepository.save(ps);

                    orderItemSerialRepository.save(OrderItemSerial.builder()
                            .orderId(posOrder.getId())
                            .orderItemId(savedItem.getId())
                            .serial(ps)
                            .serialStatus("RESERVED_ORDER")
                            .scannedByStaffId(actor.getId())
                            .build());
                }
            } else {
                int nextQty = inv.getQuantity() - qty;
                int unchangedReserved = inv.getReservedQuantity();
                inv.setQuantity(nextQty);
                storeInventoryRepository.save(inv);

                inventoryTransactionRepository.save(InventoryTransaction.builder()
                        .store(store)
                        .sku(sku)
                        .transactionType("POS_DIRECT_DEDUCT")
                        .quantityChange(-qty)
                        .reservedChange(0)
                        .transferHoldChange(0)
                        .quantityAfter(nextQty)
                        .reservedAfter(unchangedReserved)
                        .referenceType("POS_ORDER")
                        .referenceId(posOrder.getId())
                        .performedByUserId(actor.getId())
                        .note("Bán trực tiếp tại quầy POS " + orderCode)
                        .build());

                short wMonths = prod.getWarrantyMonths() != null ? prod.getWarrantyMonths() : 12;
                Instant expiresAt = now.atZone(ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(wMonths).toInstant();

                for (String imei : scannedForSku) {
                    ProductSerial ps = lockedSerialByImei.get(imei);
                    ps.setStatus("SOLD");
                    ps.setCurrentStoreId(null);
                    ps.setSoldStoreId(storeId);
                    ps.setSoldToUserId(linkedUserId);
                    ps.setCustomerPhone(posOrder.getCustomerPhone());
                    ps.setCustomerName(posOrder.getCustomerName());
                    ps.setSoldAt(now);
                    ps.setWarrantyMonths(wMonths);
                    ps.setWarrantyActivatedAt(now);
                    ps.setWarrantyExpiresAt(expiresAt);
                    ps.setWarrantyStatus("ACTIVE");
                    productSerialRepository.save(ps);

                    orderItemSerialRepository.save(OrderItemSerial.builder()
                            .orderId(posOrder.getId())
                            .orderItemId(savedItem.getId())
                            .serial(ps)
                            .serialStatus("SOLD")
                            .scannedByStaffId(actor.getId())
                            .build());
                }
            }
        }

        if (linkedUserId != null) {
            promotionService.recordVoucherUsage(voucherRes.voucherId(), linkedUserId, posOrder.getId(), voucherRes.discountAmount());
            loyaltyService.recordRedeemTransaction(linkedUserId, posOrder.getId(), orderCode, redeemRes.redeemedPoints(), redeemRes.otpVerified());
            if (!isPendingVietQr) {
                int earned = loyaltyService.awardPointsAndRefreshTierOnOrderCompleted(posOrder);
                if (earned > 0) {
                    posOrder.setLoyaltyPointsEarned(earned);
                    orderRepository.save(posOrder);
                }
            }
        }

        if (Boolean.TRUE.equals(req.getRequiresVatInvoice())) {
            vatInvoiceService.registerPendingInvoiceForOrder(posOrder, savedOrderItems, req.getVatInvoiceInfo());
            if (!isPendingVietQr) {
                vatInvoiceService.autoIssueIfRequiredOnCompletedOrder(posOrder);
            }
        }

        paymentTransactionRepository.save(PaymentTransaction.builder()
                .orderId(posOrder.getId())
                .transactionCode("TX-" + orderCode)
                .paymentProvider(paymentMethod)
                .amount(payableTotal)
                .status(isPendingVietQr ? "PENDING" : "SUCCESS")
                .vietqrString(isPendingVietQr ? orderService.buildVietQrImageUrl(payableTotal, orderCode) : null)
                .bankAccountNo(isPendingVietQr ? orderService.getVietqrAccountNo() : null)
                .transferContent(isPendingVietQr ? orderCode : null)
                .expiresAt(paymentExpiresAt)
                .paidAt(isPendingVietQr ? null : now)
                .build());

        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(posOrder.getId())
                .fromStatus(null)
                .toStatus(isPendingVietQr ? "PENDING" : "COMPLETED")
                .changedByUserId(actor.getId())
                .changeSource("STAFF")
                .note(isPendingVietQr
                        ? "Khởi tạo hóa đơn POS chờ khách quét mã VietQR tự động trong 15 phút tại " + store.getName()
                        : "Hoàn tất bán lẻ trực tiếp tại quầy POS (" + paymentMethod + ") tại " + store.getName())
                .build());

        return orderService.getOrderDetailInternal(posOrder);
    }

    @Transactional(readOnly = true)
    public OrderService.OrderDetailDto getPosOrderDetail(User actor, Long orderId) {
        Order order = orderRepository.findByIdWithStore(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy hóa đơn POS #" + orderId));
        if (!"IN_STORE_POS".equals(order.getOrderChannel())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "NOT_POS_ORDER",
                    "Đơn hàng này không thuộc kênh bán hàng tại quầy POS.");
        }
        storeScopeGuard.assertCanAccessStore(actor, order.getStore().getId());
        return orderService.getOrderDetailInternal(order);
    }

    @Transactional
    public OrderService.OrderDetailDto cancelPendingPosQrOrder(User actor, Long orderId, String reason) {
        Order lockedOrder = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy hóa đơn POS #" + orderId));
        if (!"IN_STORE_POS".equals(lockedOrder.getOrderChannel())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "NOT_POS_ORDER",
                    "Đơn hàng này không thuộc kênh bán hàng tại quầy POS.");
        }
        storeScopeGuard.assertCanAccessStore(actor, lockedOrder.getStore().getId());

        if ("PAID".equals(lockedOrder.getPaymentStatus()) || "COMPLETED".equals(lockedOrder.getOrderStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "POS_ORDER_ALREADY_PAID",
                    "Hóa đơn POS đã nhận thanh toán thành công, không thể hủy phiên chờ QR.");
        }
        if ("CANCELLED".equals(lockedOrder.getOrderStatus())) {
            return orderService.getOrderDetailInternal(lockedOrder);
        }
        return orderService.cancelUnpaidPosOrderByStaff(actor, lockedOrder, reason);
    }

    /**
     * Chỉ được gọi tự động từ SepayWebhookService khi nhận biến động số dư khớp chính xác tổng tiền hóa đơn POS.
     * Tuyệt đối không cho phép thu ngân bấm xác nhận thu tiền thủ công tại quầy POS.
     */
    @Transactional
    public void finalizePaidPosQrOrder(
            Order lockedPosOrder,
            String provider,
            String gatewayTxId,
            Map<String, Object> rawPayload,
            Instant now
    ) {
        if ("COMPLETED".equals(lockedPosOrder.getOrderStatus()) && "PAID".equals(lockedPosOrder.getPaymentStatus())) {
            return;
        }

        Store store = lockedPosOrder.getStore();
        List<OrderItem> items = orderItemRepository.findByOrderIdWithSku(lockedPosOrder.getId());

        Map<Long, Integer> qtyBySku = new LinkedHashMap<>();
        for (OrderItem oi : items) {
            qtyBySku.merge(oi.getSku().getId(), oi.getQuantity(), Integer::sum);
        }
        List<Long> sortedSkuIds = qtyBySku.keySet().stream().sorted().toList();

        Map<Long, StoreInventory> lockedInvMap = storeInventoryRepository
                .findByStoreIdAndSkuIdInForUpdate(store.getId(), sortedSkuIds)
                .stream()
                .collect(Collectors.toMap(si -> si.getSku().getId(), si -> si));

        for (Long skuId : sortedSkuIds) {
            StoreInventory inv = lockedInvMap.get(skuId);
            int qty = qtyBySku.get(skuId);
            if (inv == null || inv.getQuantity() < qty) {
                throw new AppException(HttpStatus.CONFLICT, "POS_STOCK_DEPLETED",
                        "Tồn kho vật lý tại quầy không đủ để hoàn tất xuất bán hóa đơn POS " + lockedPosOrder.getOrderCode());
            }
            int nextQty = inv.getQuantity() - qty;
            int nextReserved = Math.max(0, inv.getReservedQuantity() - qty);
            inv.setQuantity(nextQty);
            inv.setReservedQuantity(nextReserved);
            storeInventoryRepository.save(inv);

            inventoryTransactionRepository.save(InventoryTransaction.builder()
                    .store(store)
                    .sku(inv.getSku())
                    .transactionType("ORDER_FULFILL_DEDUCT")
                    .quantityChange(-qty)
                    .reservedChange(-qty)
                    .transferHoldChange(0)
                    .quantityAfter(nextQty)
                    .reservedAfter(nextReserved)
                    .referenceType("POS_ORDER")
                    .referenceId(lockedPosOrder.getId())
                    .performedByUserId(lockedPosOrder.getProcessedByStaffId())
                    .note("Hoàn tất xuất bán tự động sau khi nhận tiền SePay VietQR (" + gatewayTxId + ")")
                    .build());
        }

        List<OrderItemSerial> boundSerials = orderItemSerialRepository.findByOrderIdWithSerial(lockedPosOrder.getId());
        if (!boundSerials.isEmpty()) {
            Map<Long, OrderItem> itemById = items.stream()
                    .collect(Collectors.toMap(OrderItem::getId, oi -> oi));
            List<String> serialNums = boundSerials.stream()
                    .map(ois -> ois.getSerial().getSerialNumber())
                    .toList();
            Map<String, ProductSerial> lockedSerialMap = productSerialRepository.findBySerialNumberInForUpdate(serialNums)
                    .stream()
                    .collect(Collectors.toMap(ProductSerial::getSerialNumber, ps -> ps));

            for (OrderItemSerial ois : boundSerials) {
                ProductSerial ps = lockedSerialMap.get(ois.getSerial().getSerialNumber());
                OrderItem oi = itemById.get(ois.getOrderItemId());
                short wMonths = (oi != null && oi.getSku().getProduct().getWarrantyMonths() != null)
                        ? oi.getSku().getProduct().getWarrantyMonths()
                        : 12;
                Instant wExpires = now.atZone(ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(wMonths).toInstant();

                ps.setStatus("SOLD");
                ps.setCurrentStoreId(null);
                ps.setSoldStoreId(store.getId());
                ps.setSoldToUserId(lockedPosOrder.getUserId());
                ps.setCustomerPhone(lockedPosOrder.getCustomerPhone());
                ps.setCustomerName(lockedPosOrder.getCustomerName());
                ps.setSoldAt(now);
                ps.setWarrantyMonths(wMonths);
                ps.setWarrantyActivatedAt(now);
                ps.setWarrantyExpiresAt(wExpires);
                ps.setWarrantyStatus("ACTIVE");
                productSerialRepository.save(ps);

                ois.setSerialStatus("SOLD");
                orderItemSerialRepository.save(ois);
            }
        }

        lockedPosOrder.setPaymentStatus("PAID");
        lockedPosOrder.setActualPaymentMethod("BANK_TRANSFER");
        lockedPosOrder.setPaidAt(now);
        lockedPosOrder.setOrderStatus("COMPLETED");
        lockedPosOrder.setCompletedAt(now);
        orderRepository.save(lockedPosOrder);

        if (lockedPosOrder.getUserId() != null) {
            int earned = loyaltyService.awardPointsAndRefreshTierOnOrderCompleted(lockedPosOrder);
            if (earned > 0) {
                lockedPosOrder.setLoyaltyPointsEarned(earned);
                orderRepository.save(lockedPosOrder);
            }
        }

        if (Boolean.TRUE.equals(lockedPosOrder.getRequiresVatInvoice())) {
            vatInvoiceService.autoIssueIfRequiredOnCompletedOrder(lockedPosOrder);
        }

        PaymentTransaction tx = paymentTransactionRepository
                .findTopByOrderIdOrderByCreatedAtDescIdDesc(lockedPosOrder.getId())
                .filter(existing -> existing.getGatewayTransactionId() == null)
                .orElseGet(() -> PaymentTransaction.builder()
                        .orderId(lockedPosOrder.getId())
                        .transactionCode("TX-" + lockedPosOrder.getOrderCode() + "-" + (System.currentTimeMillis() % 100000))
                        .paymentProvider(provider)
                        .amount(lockedPosOrder.getTotalAmount())
                        .build());
        tx.setPaymentProvider(provider);
        tx.setStatus("SUCCESS");
        tx.setGatewayTransactionId(gatewayTxId);
        tx.setIpnSignatureVerified(true);
        tx.setRawCallbackPayload(rawPayload);
        tx.setPaidAt(now);
        paymentTransactionRepository.save(tx);

        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(lockedPosOrder.getId())
                .fromStatus("PENDING")
                .toStatus("COMPLETED")
                .changeSource("SEPAY_WEBHOOK")
                .note("Xác nhận tự động tiền vào qua SePay VietQR (" + gatewayTxId + "): Hoàn tất xuất bán & kích hoạt bảo hành điện tử")
                .build());
    }

    private User resolvePosCustomer(CreatePosOrderRequest req) {
        if (req.getCustomerIdentifier() != null && !req.getCustomerIdentifier().isBlank()) {
            String idf = req.getCustomerIdentifier().trim();
            Optional<User> opt = idf.contains("@")
                    ? userRepository.findByEmailIgnoreCase(idf)
                    : userRepository.findByPhoneNumber(idf);
            if (opt.isPresent() && opt.get().getRole() == Role.CUSTOMER) {
                return opt.get();
            }
        }
        if (req.getCustomerEmail() != null && !req.getCustomerEmail().isBlank()) {
            Optional<User> byEmail = userRepository.findByEmailIgnoreCase(req.getCustomerEmail().trim());
            if (byEmail.isPresent() && byEmail.get().getRole() == Role.CUSTOMER) {
                return byEmail.get();
            }
        }
        if (req.getCustomerPhone() != null && !req.getCustomerPhone().isBlank()) {
            Optional<User> byPhone = userRepository.findByPhoneNumber(req.getCustomerPhone().trim());
            if (byPhone.isPresent() && byPhone.get().getRole() == Role.CUSTOMER) {
                return byPhone.get();
            }
        }
        return null;
    }
}
