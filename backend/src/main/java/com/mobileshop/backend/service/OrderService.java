package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.security.StoreScopeGuard;
import com.mobileshop.backend.util.ImeiValidator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Dịch vụ Điều phối Đơn hàng Đa kênh O2O Trung tâm:
 * - CN 11, 13, 14, 15, 16: Giao tận nơi 1 kho, COD/VietQR, Lịch sử N IMEI, Hủy đơn, Hoàn kho DELIVERY_FAILED & Kế toán hoàn tiền.
 * - CN 23: Định giá Combo phụ kiện mua kèm phía Server.
 * - CN 24: Tự động tách Đơn gốc (Parent Order) & các Đơn con (Sub-orders) đa kho tối ưu số kiện + Haversine.
 * - CN 25: Đặt giữ hàng Nhận tại cửa hàng (Click & Collect 24 giờ) + Thông báo đẩy PWA khi READY_FOR_PICKUP.
 * - CN 26: Khởi tạo giao dịch Thanh toán Chuyển khoản SePay VietQR tự động hạn 15 phút & xử lý tiền về muộn.
 * - CN 29 & 30: Xử lý đơn chi nhánh, Pessimistic Lock chống bán âm & hỗ trợ Background Jobs thu hồi tồn treo.
 * - CN 40, 41, 42, 43: Tích hợp Flash Sale, Voucher, Cước vận chuyển 3PL, Hóa đơn điện tử VAT & Điểm thưởng Loyalty.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OrderService {

    private static final BigDecimal DEFAULT_DELIVERY_SHIPPING_FEE = new BigDecimal("30000.00");
    private static final Set<String> CUSTOMER_CANCELLABLE_STATUSES = Set.of(
            "PENDING", "CONFIRMED", "PREPARING", "READY_FOR_PICKUP"
    );
    private static final Set<String> ACTIVE_SERIAL_STATUSES = Set.of(
            "RESERVED_ORDER", "SHIPPING_WITH_ORDER", "SOLD"
    );
    private static final DateTimeFormatter CODE_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderItemSerialRepository orderItemSerialRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final ShipmentRepository shipmentRepository;
    private final ShipmentTrackingLogRepository shipmentTrackingLogRepository;
    private final VatInvoiceRepository vatInvoiceRepository;
    private final StoreRepository storeRepository;
    private final StoreInventoryRepository storeInventoryRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final ProductSkuRepository productSkuRepository;
    private final ProductSerialRepository productSerialRepository;
    private final CrossSellComboRepository crossSellComboRepository;
    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final UserAddressRepository userAddressRepository;
    private final UserRepository userRepository;
    private final GeocodingService geocodingService;
    private final PromotionService promotionService;
    private final LoyaltyService loyaltyService;
    private final VatInvoiceService vatInvoiceService;
    private final NotificationService notificationService;
    private final SystemConfigService systemConfigService;
    private final StoreScopeGuard storeScopeGuard;

    @Value("${vietqr.bank-id:MB}")
    private String vietqrBankId;

    @Value("${vietqr.account-no:0988777666}")
    private String vietqrAccountNo;

    @Value("${vietqr.account-name:CONG TY TNHH MOBILESTORE}")
    private String vietqrAccountName;

    @Value("${vietqr.qr-provider:SEPAY}")
    private String vietqrQrProvider;

    // =========================================================================
    // DTO REQUESTS & RESPONSES
    // =========================================================================

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RequestedSkuQty {
        @NotNull
        private Long skuId;
        @Min(1)
        private int quantity;
        private Long crossSellComboId;

        public RequestedSkuQty(Long skuId, int quantity) {
            this.skuId = skuId;
            this.quantity = quantity;
        }
    }

    @Data
    public static class EvaluateFulfillmentRequest {
        private Long addressId;
        private Double latitude;
        private Double longitude;
        private String carrierCode;
        private List<RequestedSkuQty> items;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StoreCartMatchDto {
        private Long storeId;
        private String storeCode;
        private String storeName;
        private String storeAddress;
        private Double distanceKm;
        private Boolean canFulfillAllItems;
        private Integer matchedSkuCount;
        private Integer totalSkuCount;
        private List<Long> availableSkuIds;
        private List<String> availableSkuLabels;
        private List<String> missingSkuLabels;
        private BigDecimal estimatedShippingFee;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SplitCartSuggestionGroupDto {
        private Long storeId;
        private String storeCode;
        private String storeName;
        private String storeAddress;
        private Double distanceKm;
        private List<Long> skuIds;
        private List<String> skuLabels;
        private List<RequestedSkuQty> allocatedItems;
        private BigDecimal estimatedShippingFee;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FulfillmentEvaluationDto {
        private Boolean chainHasEnoughStock;
        private Boolean singleStoreCanFulfillAll;
        private Boolean requiresSplitCartByStore;
        private List<String> chainOutOfStockSkus;
        private StoreCartMatchDto recommendedStore;
        private List<StoreCartMatchDto> storeEvaluations;
        private List<SplitCartSuggestionGroupDto> splitCartSuggestions;
        private BigDecimal totalEstimatedShippingFee;
        private String guidanceMessage;
    }

    @Data
    public static class PlaceDeliveryOrderRequest {
        // DELIVERY (mặc định) hoặc CLICK_AND_COLLECT (CN 25)
        private String orderChannel = "DELIVERY";

        private Long addressId;
        private Long preferredStoreId;

        // Phục vụ Click & Collect 24h (CN 25)
        private Long pickupStoreId;
        private Instant expectedPickupAt;

        // Phục vụ xác nhận minh bạch Tách đơn đa kho tự động (CN 24)
        private Boolean allowSplitOrder = false;

        // Đơn vị vận chuyển 3PL lựa chọn (GHN | GHTK) (CN 41)
        private String carrierCode = "GHN";

        // Trường địa chỉ trực tiếp nếu khách chưa chọn addressId có sẵn
        private String recipientName;
        private String recipientPhone;
        private String province;
        private String district;
        private String ward;
        private String streetAddress;
        private Double latitude;
        private Double longitude;
        private Boolean saveToAddressBook = false;

        @NotBlank(message = "Phương thức thanh toán là bắt buộc")
        private String paymentMethod;

        // Khuyến mại Flash Sale, Voucher (CN 40) & Điểm thưởng VIP Loyalty (CN 43)
        private Boolean applyFlashSale = false;
        private String voucherCode;
        private Integer loyaltyPointsToRedeem = 0;
        private String loyaltyOtpCode;

        // Hóa đơn Điện tử VAT cho doanh nghiệp (CN 42)
        private Boolean requiresVatInvoice = false;
        @Valid
        private VatInvoiceService.VatInvoiceRequestInput vatInvoiceInfo;

        @Size(max = 500)
        private String note;

        private List<RequestedSkuQty> items;
    }

    @Data
    public static class CancelOrderRequest {
        @NotBlank(message = "Vui lòng nhập lý do hủy đơn hàng")
        @Size(min = 3, max = 255, message = "Lý do hủy đơn phải từ 3 đến 255 ký tự")
        private String cancelReason;
    }

    @Data
    public static class ScanSerialRequest {
        @NotBlank(message = "Mã IMEI không được để trống")
        private String serialNumber;
    }

    @Data
    public static class UpdateOrderStatusRequest {
        @NotBlank(message = "Trạng thái mới không được để trống")
        private String nextStatus;

        @Size(max = 255)
        private String note;
    }

    @Data
    public static class ConfirmReturnRestockRequest {
        private List<String> scannedImeis;

        @NotBlank(message = "Ghi chú đối soát hoàn kho không được để trống")
        @Size(max = 255)
        private String note;
    }

    @Data
    public static class ConfirmPaymentRequest {
        @Size(max = 100)
        private String gatewayTransactionId;

        @Size(max = 255)
        private String note;
    }

    @Data
    public static class ConfirmCashPaymentRequest {
        @Size(max = 255)
        private String note;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ConfirmCashPaymentResponse {
        private boolean alreadyPaid;
        private String infoMessage;
        private OrderDetailDto order;
    }

    @Data
    public static class ProcessRefundRequest {
        @NotBlank(message = "Loại hoàn tiền là bắt buộc (REFUNDED | PARTIALLY_REFUNDED)")
        private String refundType;

        private BigDecimal refundAmount;

        @Size(max = 100)
        private String bankReferenceCode;

        @NotBlank(message = "Ghi chú đối soát hoàn tiền không được để trống")
        @Size(max = 255)
        private String note;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AssignedSerialDto {
        private Long id;
        private Long serialId;
        private String serialNumber;
        private String serialStatus;
        private Instant warrantyActivatedAt;
        private Instant warrantyExpiresAt;
        private String replacedByImei;
        private Instant scannedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderItemDto {
        private Long id;
        private Long skuId;
        private Long productId;
        private String skuCode;
        private String productSlug;
        private String thumbnailUrl;
        private String productNameSnapshot;
        private String skuNameSnapshot;
        private Map<String, Object> variantAttributesSnapshot;
        private Boolean requiresSerial;
        private Integer quantity;
        private BigDecimal listPrice;
        private BigDecimal unitPrice;
        private BigDecimal discountAmount;
        private BigDecimal vatRate;
        private BigDecimal vatAmount;
        private BigDecimal totalAmount;
        private Long flashSaleItemId;
        private Long crossSellComboId;
        private Integer activeSerialCount;
        private List<String> assignedImeis;
        private List<AssignedSerialDto> serialDetails;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PaymentInfoDto {
        private String transactionCode;
        private String paymentProvider;
        private String status;
        private BigDecimal amount;
        private String bankId;
        private String bankAccountNo;
        private String bankAccountName;
        private String transferContent;
        private String vietqrImageUrl;
        private Instant expiresAt;
        private String gatewayTransactionId;
        private Instant paidAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ShipmentSummaryDto {
        private Long id;
        private String carrierCode;
        private String trackingCode;
        private String shippingLabelUrl;
        private Integer totalWeightGrams;
        private BigDecimal codCollectAmount;
        private BigDecimal carrierShippingFee;
        private String shipmentStatus;
        private Instant pushedAt;
        private Instant deliveredAt;
        private List<ShipmentTrackingLog> trackingLogs;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderHistoryDto {
        private Long id;
        private String fromStatus;
        private String toStatus;
        private Long changedByUserId;
        private String changeSource;
        private String note;
        private Instant createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderDetailDto {
        private Long id;
        private String orderCode;
        private Long parentOrderId;
        private String parentOrderCode;
        private Boolean isSplitParent;
        private String orderChannel;
        private Long storeId;
        private String storeCode;
        private String storeName;
        private String storeAddress;
        private String storeHotline;
        private Double storeLatitude;
        private Double storeLongitude;
        private Long userId;
        private String customerName;
        private String customerPhone;
        private String customerEmail;
        private String shippingProvince;
        private String shippingDistrict;
        private String shippingWard;
        private String shippingStreetAddress;
        private String shippingAddress;
        private Double shippingLatitude;
        private Double shippingLongitude;
        private BigDecimal distanceKm;
        private Instant expectedPickupAt;
        private Instant pickupHoldExpiresAt;
        private String pickupCode;
        private String paymentMethod;
        private String actualPaymentMethod;
        private Long paymentConfirmedByUserId;
        private String paymentConfirmedByName;
        private Boolean vietqrEligible;
        private String paymentStatus;
        private Instant paymentExpiresAt;
        private Instant paidAt;
        private String orderStatus;
        private Boolean canCustomerCancel;
        private BigDecimal subtotalAmount;
        private BigDecimal shippingFee;
        private Long voucherId;
        private BigDecimal voucherDiscountAmount;
        private BigDecimal comboDiscountAmount;
        private Integer loyaltyPointsRedeemed;
        private BigDecimal loyaltyDiscountAmount;
        private Integer loyaltyPointsEarned;
        private BigDecimal totalVatAmount;
        private BigDecimal totalAmount;
        private BigDecimal refundedAmount;
        private Boolean requiresVatInvoice;
        private VatInvoiceService.VatInvoiceDto vatInvoice;
        private ShipmentSummaryDto shipment;
        private String note;
        private String cancelReason;
        private Instant cancelledAt;
        private Instant completedAt;
        private Instant createdAt;
        private List<OrderItemDto> items;
        private PaymentInfoDto paymentInfo;
        private List<OrderHistoryDto> histories;
        private List<OrderDetailDto> subOrders;
    }

    private record CheckoutLineDraft(Long skuId, int quantity, Long crossSellComboId) {}

    private record PricedLineItem(
            ProductSku sku,
            int quantity,
            BigDecimal listPrice,
            BigDecimal unitPrice,
            BigDecimal lineTotal,
            BigDecimal comboSavings,
            BigDecimal vatRate,
            BigDecimal lineVat,
            Long flashSaleItemId,
            Long crossSellComboId
    ) {}

    // =========================================================================
    // 1. ĐÁNH GIÁ KHO PHỤC VỤ & TÍNH PHƯƠNG ÁN TÁCH ĐƠN SUB-ORDERS TỐI ƯU (CN 11, 24, 41)
    // =========================================================================

    @Transactional(readOnly = true)
    public FulfillmentEvaluationDto evaluateDeliveryFulfillment(User currentUser, EvaluateFulfillmentRequest req) {
        storeScopeGuard.requireAuthenticated(currentUser);

        List<CheckoutLineDraft> drafts = resolveRequestedLineDrafts(currentUser, req != null ? req.getItems() : null);
        Map<Long, Integer> requestedQtyBySku = mergeQtyBySku(drafts);
        if (requestedQtyBySku.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "EMPTY_CHECKOUT_ITEMS",
                    "Vui lòng tích chọn ít nhất 1 sản phẩm trong giỏ hàng để kiểm tra kho giao hàng.");
        }

        double[] coords = resolveCoordinatesForEvaluation(
                currentUser,
                req != null ? req.getAddressId() : null,
                req != null ? req.getLatitude() : null,
                req != null ? req.getLongitude() : null
        );
        String carrier = req != null && req.getCarrierCode() != null ? req.getCarrierCode() : "GHN";
        return computeFulfillmentEvaluation(requestedQtyBySku, coords[0], coords[1], carrier);
    }

    public BigDecimal calculateStandardShippingFee(String carrierCode, double distanceKm, int totalWeightGrams, BigDecimal packageSubtotal) {
        BigDecimal freeThreshold = systemConfigService.getDecimal("FREE_SHIPPING_THRESHOLD_VND", new BigDecimal("10000000"));
        if (packageSubtotal != null && packageSubtotal.compareTo(freeThreshold) >= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        String carrier = carrierCode != null ? carrierCode.trim().toUpperCase(Locale.ROOT) : "GHN";
        BigDecimal baseFee = "GHTK".equals(carrier) ? new BigDecimal("25000") : new BigDecimal("28000");

        BigDecimal distanceSurcharge = BigDecimal.ZERO;
        if (distanceKm > 500) {
            distanceSurcharge = new BigDecimal("18000");
        } else if (distanceKm > 50) {
            distanceSurcharge = new BigDecimal("12000");
        } else if (distanceKm > 12) {
            distanceSurcharge = new BigDecimal("6000");
        }

        int extraHalfKgs = Math.max(0, (totalWeightGrams - 500 + 499) / 500);
        BigDecimal weightSurcharge = BigDecimal.valueOf(extraHalfKgs * 4000L);

        return baseFee.add(distanceSurcharge).add(weightSurcharge).setScale(2, RoundingMode.HALF_UP);
    }

    private FulfillmentEvaluationDto computeFulfillmentEvaluation(
            Map<Long, Integer> requestedQtyBySku,
            double destLat,
            double destLng,
            String carrierCode
    ) {
        List<ProductSku> skus = productSkuRepository.findByIdInWithProduct(requestedQtyBySku.keySet());
        Map<Long, ProductSku> skuMap = skus.stream().collect(Collectors.toMap(ProductSku::getId, s -> s));
        if (skuMap.size() != requestedQtyBySku.size()) {
            throw new AppException(HttpStatus.NOT_FOUND, "SKU_NOT_FOUND", "Có biến thể SKU không còn tồn tại trên hệ thống.");
        }

        List<Store> candidateStores = storeRepository.findActiveOnlineStoresOrderedByDistance(destLat, destLng);
        List<StoreInventory> allInv = storeInventoryRepository.findBySkuIdInAndActiveStores(requestedQtyBySku.keySet());

        Map<String, Integer> availByStoreAndSku = new HashMap<>();
        Map<Long, Integer> chainAvailBySku = new HashMap<>();
        Set<Long> onlineStoreIds = candidateStores.stream().map(Store::getId).collect(Collectors.toSet());

        for (StoreInventory inv : allInv) {
            if (!onlineStoreIds.contains(inv.getStore().getId())) continue;
            int avail = inv.getAvailableQuantity();
            availByStoreAndSku.put(inv.getStore().getId() + ":" + inv.getSku().getId(), avail);
            chainAvailBySku.merge(inv.getSku().getId(), avail, Integer::sum);
        }

        List<String> chainOutOfStock = new ArrayList<>();
        int fullOrderWeight = 0;
        BigDecimal fullOrderRoughSub = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> entry : requestedQtyBySku.entrySet()) {
            ProductSku sku = skuMap.get(entry.getKey());
            int qty = entry.getValue();
            fullOrderWeight += (sku.getWeightGrams() != null ? sku.getWeightGrams() : 250) * qty;
            fullOrderRoughSub = fullOrderRoughSub.add(sku.getSalePrice().multiply(BigDecimal.valueOf(qty)));
            int totalChain = chainAvailBySku.getOrDefault(entry.getKey(), 0);
            if (!Boolean.TRUE.equals(sku.getIsActive()) || !Boolean.TRUE.equals(sku.getProduct().getIsActive()) || totalChain < qty) {
                chainOutOfStock.add(String.format("%s (%s) — Cần %d, toàn chuỗi còn %d",
                        sku.getProduct().getName(), sku.getName(), qty, Math.max(0, totalChain)));
            }
        }

        List<StoreCartMatchDto> storeMatches = new ArrayList<>();
        for (Store st : candidateStores) {
            Double rawDist = storeRepository.calculateDistanceKm(destLat, destLng, st.getLatitude(), st.getLongitude());
            double distKm = rawDist != null ? Math.round(rawDist * 100.0) / 100.0 : 0.0;

            List<Long> availIds = new ArrayList<>();
            List<String> availLabels = new ArrayList<>();
            List<String> missingLabels = new ArrayList<>();

            for (Map.Entry<Long, Integer> entry : requestedQtyBySku.entrySet()) {
                ProductSku sku = skuMap.get(entry.getKey());
                int storeAvail = availByStoreAndSku.getOrDefault(st.getId() + ":" + sku.getId(), 0);
                String label = sku.getProduct().getName() + " (" + sku.getName() + ")";
                if (storeAvail >= entry.getValue()) {
                    availIds.add(sku.getId());
                    availLabels.add(label + " [Còn " + storeAvail + "]");
                } else {
                    missingLabels.add(label + " [Cần " + entry.getValue() + ", còn " + storeAvail + "]");
                }
            }

            storeMatches.add(StoreCartMatchDto.builder()
                    .storeId(st.getId())
                    .storeCode(st.getCode())
                    .storeName(st.getName())
                    .storeAddress(st.getAddress())
                    .distanceKm(distKm)
                    .canFulfillAllItems(missingLabels.isEmpty())
                    .matchedSkuCount(availIds.size())
                    .totalSkuCount(requestedQtyBySku.size())
                    .availableSkuIds(availIds)
                    .availableSkuLabels(availLabels)
                    .missingSkuLabels(missingLabels)
                    .estimatedShippingFee(calculateStandardShippingFee(carrierCode, distKm, fullOrderWeight, fullOrderRoughSub))
                    .build());
        }

        StoreCartMatchDto recommended = chainOutOfStock.isEmpty()
                ? storeMatches.stream().filter(StoreCartMatchDto::getCanFulfillAllItems).findFirst().orElse(null)
                : null;

        boolean chainEnough = chainOutOfStock.isEmpty();
        boolean singleStoreOk = recommended != null;
        boolean needSplit = chainEnough && !singleStoreOk;

        // CN 24 Bước 3: Thuật toán gom nhóm tối ưu (ưu tiên ít số kiện nhất & khoảng cách Haversine gần nhất,
        // hỗ trợ cả trường hợp 1 SKU số lượng lớn nằm rải ở nhiều kho)
        List<SplitCartSuggestionGroupDto> splitSuggestions = new ArrayList<>();
        BigDecimal totalEstShip = singleStoreOk ? recommended.getEstimatedShippingFee() : BigDecimal.ZERO;

        if (needSplit) {
            Map<Long, Integer> remainingQtyBySku = new LinkedHashMap<>(requestedQtyBySku);
            Map<String, Integer> mutableAvail = new HashMap<>(availByStoreAndSku);

            while (!remainingQtyBySku.isEmpty()) {
                StoreCartMatchDto bestStore = null;
                Map<Long, Integer> bestAllocation = Map.of();
                int bestFullSkusCount = -1;
                int bestTotalUnitsCovered = -1;

                for (StoreCartMatchDto sm : storeMatches) {
                    Map<Long, Integer> candidateAlloc = new LinkedHashMap<>();
                    int fullSkus = 0;
                    int unitsCovered = 0;
                    for (Map.Entry<Long, Integer> rem : remainingQtyBySku.entrySet()) {
                        int availAtStore = mutableAvail.getOrDefault(sm.getStoreId() + ":" + rem.getKey(), 0);
                        if (availAtStore > 0) {
                            int take = Math.min(rem.getValue(), availAtStore);
                            candidateAlloc.put(rem.getKey(), take);
                            unitsCovered += take;
                            if (take == rem.getValue()) {
                                fullSkus++;
                            }
                        }
                    }
                    if (unitsCovered <= 0) continue;

                    // Ưu tiên kho gom được trọn vẹn nhiều dòng SKU nhất -> tổng số đơn vị nhiều nhất -> Haversine gần nhất (storeMatches đã sort distance ASC)
                    if (fullSkus > bestFullSkusCount
                            || (fullSkus == bestFullSkusCount && unitsCovered > bestTotalUnitsCovered)) {
                        bestStore = sm;
                        bestAllocation = candidateAlloc;
                        bestFullSkusCount = fullSkus;
                        bestTotalUnitsCovered = unitsCovered;
                    }
                }

                if (bestStore == null || bestAllocation.isEmpty()) {
                    break;
                }

                List<Long> coveredSkuIds = new ArrayList<>(bestAllocation.keySet());
                List<RequestedSkuQty> allocatedList = new ArrayList<>();
                List<String> labels = new ArrayList<>();
                int pkgWeight = 0;
                BigDecimal pkgSubtotal = BigDecimal.ZERO;

                for (Map.Entry<Long, Integer> alloc : bestAllocation.entrySet()) {
                    Long skuId = alloc.getKey();
                    int takeQty = alloc.getValue();
                    ProductSku s = skuMap.get(skuId);
                    allocatedList.add(new RequestedSkuQty(skuId, takeQty));
                    labels.add(s.getProduct().getName() + " (" + s.getName() + " ×" + takeQty + ")");
                    pkgWeight += (s.getWeightGrams() != null ? s.getWeightGrams() : 250) * takeQty;
                    pkgSubtotal = pkgSubtotal.add(s.getSalePrice().multiply(BigDecimal.valueOf(takeQty)));

                    int left = remainingQtyBySku.get(skuId) - takeQty;
                    if (left <= 0) {
                        remainingQtyBySku.remove(skuId);
                    } else {
                        remainingQtyBySku.put(skuId, left);
                    }
                    mutableAvail.put(bestStore.getStoreId() + ":" + skuId,
                            mutableAvail.getOrDefault(bestStore.getStoreId() + ":" + skuId, 0) - takeQty);
                }

                BigDecimal pkgShipFee = calculateStandardShippingFee(carrierCode, bestStore.getDistanceKm(), pkgWeight, pkgSubtotal);
                totalEstShip = totalEstShip.add(pkgShipFee);

                splitSuggestions.add(SplitCartSuggestionGroupDto.builder()
                        .storeId(bestStore.getStoreId())
                        .storeCode(bestStore.getStoreCode())
                        .storeName(bestStore.getStoreName())
                        .storeAddress(bestStore.getStoreAddress())
                        .distanceKm(bestStore.getDistanceKm())
                        .skuIds(coveredSkuIds)
                        .skuLabels(labels)
                        .allocatedItems(allocatedList)
                        .estimatedShippingFee(pkgShipFee)
                        .build());
            }
        }

        String guidance;
        if (!chainEnough) {
            guidance = "Một số sản phẩm không đủ tồn kho khả dụng trên toàn chuỗi: " + String.join("; ", chainOutOfStock);
        } else if (singleStoreOk) {
            guidance = "Hệ thống đã chọn chi nhánh gần nhất đáp ứng đủ 100% đơn hàng: "
                    + recommended.getStoreName() + " (cách " + recommended.getDistanceKm() + " km).";
        } else {
            guidance = "Các sản phẩm bạn chọn hiện nằm ở " + splitSuggestions.size()
                    + " chi nhánh khác nhau. Hệ thống hỗ trợ tự động tách thành " + splitSuggestions.size()
                    + " kiện hàng độc lập khi bạn xác nhận đặt hàng.";
        }

        return FulfillmentEvaluationDto.builder()
                .chainHasEnoughStock(chainEnough)
                .singleStoreCanFulfillAll(singleStoreOk)
                .requiresSplitCartByStore(needSplit)
                .chainOutOfStockSkus(chainOutOfStock)
                .recommendedStore(recommended)
                .storeEvaluations(storeMatches)
                .splitCartSuggestions(splitSuggestions)
                .totalEstimatedShippingFee(totalEstShip)
                .guidanceMessage(guidance)
                .build();
    }

    // =========================================================================
    // 2. ĐẶT HÀNG GIAO TẬN NƠI / TÁCH SUB-ORDERS / CLICK & COLLECT 24H (CN 11, 23, 24, 25, 26, 40, 41, 42, 43)
    // =========================================================================

    @Transactional
    public OrderDetailDto placeDeliveryOrder(User currentUser, PlaceDeliveryOrderRequest req) {
        storeScopeGuard.requireAuthenticated(currentUser);

        String channel = req.getOrderChannel() != null && !req.getOrderChannel().isBlank()
                ? req.getOrderChannel().trim().toUpperCase(Locale.ROOT)
                : "DELIVERY";
        if (!"DELIVERY".equals(channel) && !"CLICK_AND_COLLECT".equals(channel)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_CHANNEL",
                    "Kênh đặt hàng chỉ hỗ trợ Giao tận nơi (DELIVERY) hoặc Nhận tại cửa hàng (CLICK_AND_COLLECT).");
        }

        String paymentMethod = normalizeOnlinePaymentMethod(req.getPaymentMethod());
        if (Boolean.TRUE.equals(req.getRequiresVatInvoice())) {
            vatInvoiceService.validateVatInput(req.getVatInvoiceInfo());
        }

        List<CheckoutLineDraft> lineDrafts = resolveRequestedLineDrafts(currentUser, req.getItems());
        Map<Long, Integer> requestedQtyBySku = mergeQtyBySku(lineDrafts);
        if (requestedQtyBySku.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "EMPTY_CHECKOUT_ITEMS",
                    "Vui lòng chọn ít nhất 1 sản phẩm để đặt hàng.");
        }

        Instant now = Instant.now();
        List<Long> sortedSkuIds = requestedQtyBySku.keySet().stream().sorted().toList();
        Map<Long, ProductSku> skuMap = productSkuRepository.findByIdInWithProduct(sortedSkuIds)
                .stream()
                .collect(Collectors.toMap(ProductSku::getId, s -> s));
        if (skuMap.size() != sortedSkuIds.size()) {
            throw new AppException(HttpStatus.NOT_FOUND, "SKU_NOT_FOUND", "Có biến thể SKU không tồn tại.");
        }

        for (ProductSku sku : skuMap.values()) {
            if (!Boolean.TRUE.equals(sku.getIsActive()) || !Boolean.TRUE.equals(sku.getProduct().getIsActive())) {
                throw new AppException(HttpStatus.BAD_REQUEST, "SKU_INACTIVE",
                        "Sản phẩm '" + sku.getProduct().getName() + "' hiện đã ngừng kinh doanh.");
            }
        }

        // Nhánh 1: Đặt giữ hàng Nhận tại cửa hàng (Click & Collect 24 giờ - CN 25)
        if ("CLICK_AND_COLLECT".equals(channel)) {
            return placeClickAndCollectOrderInternal(currentUser, req, paymentMethod, lineDrafts, requestedQtyBySku, sortedSkuIds, skuMap, now);
        }

        // Nhánh 2: Đặt hàng Giao tận nơi (1 kho CN 11 hoặc Tự động Tách đơn Sub-orders đa kho CN 24)
        ResolvedShippingDestination dest = resolveShippingDestination(currentUser, req);
        String carrierCode = req.getCarrierCode() != null && !req.getCarrierCode().isBlank()
                ? req.getCarrierCode().trim().toUpperCase(Locale.ROOT)
                : "GHN";

        FulfillmentEvaluationDto eval = computeFulfillmentEvaluation(requestedQtyBySku, dest.latitude, dest.longitude, carrierCode);
        if (!Boolean.TRUE.equals(eval.getChainHasEnoughStock())) {
            throw new AppException(HttpStatus.CONFLICT, "CHAIN_OUT_OF_STOCK", eval.getGuidanceMessage());
        }

        if (!Boolean.TRUE.equals(eval.getSingleStoreCanFulfillAll()) || eval.getRecommendedStore() == null) {
            if (!Boolean.TRUE.equals(req.getAllowSplitOrder())) {
                throw new AppException(HttpStatus.CONFLICT, "SINGLE_STORE_CANNOT_FULFILL_ALL", eval.getGuidanceMessage());
            }
            return placeSplitDeliveryOrdersInternal(
                    currentUser, req, paymentMethod, carrierCode, dest, eval.getSplitCartSuggestions(),
                    lineDrafts, sortedSkuIds, skuMap, now
            );
        }

        StoreCartMatchDto chosenMatch = eval.getRecommendedStore();
        if (req.getPreferredStoreId() != null) {
            StoreCartMatchDto preferred = eval.getStoreEvaluations().stream()
                    .filter(s -> s.getStoreId().equals(req.getPreferredStoreId()) && Boolean.TRUE.equals(s.getCanFulfillAllItems()))
                    .findFirst()
                    .orElse(null);
            if (preferred != null) {
                chosenMatch = preferred;
            }
        }

        Store fulfillmentStore = storeRepository.findById(chosenMatch.getStoreId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy chi nhánh xuất hàng."));

        return createSingleStoreOrderInternal(
                currentUser,
                req,
                "DELIVERY",
                paymentMethod,
                fulfillmentStore,
                dest.recipientName,
                dest.recipientPhone,
                dest.province,
                dest.district,
                dest.ward,
                dest.streetAddress,
                dest.latitude,
                dest.longitude,
                chosenMatch.getDistanceKm(),
                carrierCode,
                lineDrafts,
                requestedQtyBySku,
                sortedSkuIds,
                skuMap,
                now
        );
    }

    private OrderDetailDto placeClickAndCollectOrderInternal(
            User currentUser,
            PlaceDeliveryOrderRequest req,
            String paymentMethod,
            List<CheckoutLineDraft> lineDrafts,
            Map<Long, Integer> requestedQtyBySku,
            List<Long> sortedSkuIds,
            Map<Long, ProductSku> skuMap,
            Instant now
    ) {
        Long pickupStoreId = req.getPickupStoreId() != null ? req.getPickupStoreId() : req.getPreferredStoreId();
        if (pickupStoreId == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "PICKUP_STORE_REQUIRED",
                    "Vui lòng chọn cửa hàng nhận máy cho đơn Đặt giữ hàng tại cửa hàng.");
        }

        Store pickupStore = storeRepository.findById(pickupStoreId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy cửa hàng nhận máy."));
        if (!Boolean.TRUE.equals(pickupStore.getIsActive())) {
            throw new AppException(HttpStatus.CONFLICT, "STORE_INACTIVE",
                    "Cửa hàng " + pickupStore.getName() + " hiện đang tạm đóng cửa.");
        }

        String rName = req.getRecipientName() != null && !req.getRecipientName().isBlank()
                ? req.getRecipientName().trim()
                : currentUser.getFullName();
        String rPhone = req.getRecipientPhone() != null && !req.getRecipientPhone().isBlank()
                ? req.getRecipientPhone().trim()
                : currentUser.getPhoneNumber();
        if (rPhone == null || !rPhone.matches("^0[0-9]{9}$")) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RECIPIENT_PHONE",
                    "Vui lòng nhập Số điện thoại liên hệ nhận máy hợp lệ (10 chữ số bắt đầu bằng 0).");
        }

        return createSingleStoreOrderInternal(
                currentUser,
                req,
                "CLICK_AND_COLLECT",
                paymentMethod,
                pickupStore,
                rName,
                rPhone,
                null,
                null,
                null,
                "Nhận trực tiếp tại cửa hàng: " + pickupStore.getAddress(),
                pickupStore.getLatitude(),
                pickupStore.getLongitude(),
                0.0,
                null,
                lineDrafts,
                requestedQtyBySku,
                sortedSkuIds,
                skuMap,
                now
        );
    }

    private OrderDetailDto createSingleStoreOrderInternal(
            User currentUser,
            PlaceDeliveryOrderRequest req,
            String channel,
            String paymentMethod,
            Store store,
            String recipientName,
            String recipientPhone,
            String province,
            String district,
            String ward,
            String streetAddress,
            Double lat,
            Double lng,
            double distanceKm,
            String carrierCode,
            List<CheckoutLineDraft> lineDrafts,
            Map<Long, Integer> requestedQtyBySku,
            List<Long> sortedSkuIds,
            Map<Long, ProductSku> skuMap,
            Instant now
    ) {
        // 1. Khóa dòng Pessimistic Lock trên store_inventories theo thứ tự sku_id ASC
        Map<Long, StoreInventory> invBySkuId = storeInventoryRepository
                .findByStoreIdAndSkuIdInForUpdate(store.getId(), sortedSkuIds)
                .stream()
                .collect(Collectors.toMap(si -> si.getSku().getId(), si -> si));

        for (Long skuId : sortedSkuIds) {
            StoreInventory inv = invBySkuId.get(skuId);
            int reqQty = requestedQtyBySku.get(skuId);
            int availNow = inv != null ? inv.getAvailableQuantity() : 0;
            if (inv == null || availNow < reqQty) {
                throw new AppException(HttpStatus.CONFLICT, "CONCURRENT_STOCK_CONFLICT",
                        "Tồn kho tại " + store.getName() + " vừa thay đổi, không đủ số lượng khả dụng (" + skuMap.get(skuId).getName() + ").");
            }
        }

        // 2. Định giá từng dòng phía Server (Flash Sale CN 40 + Combo mua kèm CN 23)
        List<PricedLineItem> pricedLines = priceLinesServerSide(
                currentUser.getId(), lineDrafts, skuMap, Boolean.TRUE.equals(req.getApplyFlashSale()), now);
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal comboDiscountTotal = BigDecimal.ZERO;
        BigDecimal totalVat = BigDecimal.ZERO;
        int totalWeightGrams = 0;

        for (PricedLineItem pl : pricedLines) {
            subtotal = subtotal.add(pl.lineTotal());
            comboDiscountTotal = comboDiscountTotal.add(pl.comboSavings());
            totalVat = totalVat.add(pl.lineVat());
            totalWeightGrams += (pl.sku().getWeightGrams() != null ? pl.sku().getWeightGrams() : 250) * pl.quantity();
        }

        BigDecimal shippingFee = "CLICK_AND_COLLECT".equals(channel)
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : (req.getCarrierCode() != null && !req.getCarrierCode().isBlank()
                        ? calculateStandardShippingFee(carrierCode, distanceKm, totalWeightGrams, subtotal)
                        : DEFAULT_DELIVERY_SHIPPING_FEE);

        // 3. Áp dụng Voucher (CN 40) & Hạng thẻ / Tiêu điểm VIP Loyalty có OTP >= 50 điểm (CN 43)
        PromotionService.AppliedVoucherResult voucherRes = promotionService.consumeVoucherForOrder(
                currentUser.getId(), req.getVoucherCode(), subtotal, now);

        BigDecimal tierDiscount = loyaltyService.calculateTierDiscountAmount(currentUser, subtotal);
        BigDecimal maxRedeemable = subtotal.add(shippingFee)
                .subtract(voucherRes.discountAmount())
                .subtract(tierDiscount)
                .max(BigDecimal.ZERO);

        int requestedPts = req.getLoyaltyPointsToRedeem() != null ? req.getLoyaltyPointsToRedeem() : 0;
        LoyaltyService.RedeemResult redeemRes = loyaltyService.redeemPointsForOrder(
                currentUser.getId(), requestedPts, req.getLoyaltyOtpCode(), maxRedeemable);

        BigDecimal totalLoyaltyDiscount = tierDiscount.add(redeemRes.discountAmount());
        BigDecimal totalAmount = subtotal.add(shippingFee)
                .subtract(voucherRes.discountAmount())
                .subtract(totalLoyaltyDiscount)
                .max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);

        String prefix = "CLICK_AND_COLLECT".equals(channel) ? "CNC" : "ORD";
        String orderCode = generateUniqueOrderCode(prefix);

        Instant paymentExpiresAt = "VIETQR".equals(paymentMethod)
                ? now.plusSeconds(systemConfigService.getInt("ONLINE_PAYMENT_TIMEOUT_MINUTES", 15) * 60L)
                : null;

        Instant pickupHoldExpiresAt = "CLICK_AND_COLLECT".equals(channel)
                ? now.plusSeconds(systemConfigService.getInt("CLICK_COLLECT_HOLD_HOURS", 24) * 3600L)
                : null;
        String pickupCode = "CLICK_AND_COLLECT".equals(channel)
                ? String.format("CC-%06d", (int) (Math.random() * 1_000_000))
                : null;

        Order order = orderRepository.save(Order.builder()
                .orderCode(orderCode)
                .isSplitParent(false)
                .orderChannel(channel)
                .store(store)
                .userId(currentUser.getId())
                .customerName(recipientName)
                .customerPhone(recipientPhone)
                .customerEmail(currentUser.getEmail())
                .shippingProvince(province)
                .shippingDistrict(district)
                .shippingWard(ward)
                .shippingStreetAddress(streetAddress)
                .shippingLatitude(lat)
                .shippingLongitude(lng)
                .distanceKm(BigDecimal.valueOf(distanceKm).setScale(2, RoundingMode.HALF_UP))
                .expectedPickupAt(req.getExpectedPickupAt())
                .pickupHoldExpiresAt(pickupHoldExpiresAt)
                .pickupCode(pickupCode)
                .paymentMethod(paymentMethod)
                .paymentStatus("UNPAID")
                .paymentExpiresAt(paymentExpiresAt)
                .orderStatus("PENDING")
                .subtotalAmount(subtotal)
                .shippingFee(shippingFee)
                .voucherId(voucherRes.voucherId())
                .voucherDiscountAmount(voucherRes.discountAmount())
                .comboDiscountAmount(comboDiscountTotal)
                .loyaltyPointsRedeemed(redeemRes.redeemedPoints())
                .loyaltyDiscountAmount(totalLoyaltyDiscount)
                .totalVatAmount(totalVat)
                .totalAmount(totalAmount)
                .refundedAmount(BigDecimal.ZERO)
                .requiresVatInvoice(Boolean.TRUE.equals(req.getRequiresVatInvoice()))
                .note(req.getNote())
                .build());

        List<OrderItem> savedItems = saveOrderItemsAndLockInventory(order, store, pricedLines, invBySkuId, currentUser.getId());

        promotionService.recordVoucherUsage(voucherRes.voucherId(), currentUser.getId(), order.getId(), voucherRes.discountAmount());
        loyaltyService.recordRedeemTransaction(currentUser.getId(), order.getId(), orderCode, redeemRes.redeemedPoints(), redeemRes.otpVerified());

        if (Boolean.TRUE.equals(req.getRequiresVatInvoice())) {
            vatInvoiceService.registerPendingInvoiceForOrder(order, savedItems, req.getVatInvoiceInfo());
        }

        createInitialPaymentTransaction(order, paymentMethod, totalAmount, paymentExpiresAt);

        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(order.getId())
                .fromStatus(null)
                .toStatus("PENDING")
                .changedByUserId(currentUser.getId())
                .changeSource("USER")
                .note(("CLICK_AND_COLLECT".equals(channel)
                        ? "Khách đặt giữ hàng 24h nhận tại " + store.getName() + " (Mã nhận: " + pickupCode + ")"
                        : "Khách đặt giao tận nơi (" + paymentMethod + ") tại " + store.getName()))
                .build());

        notificationService.sendUserNotification(
                currentUser.getId(),
                "ORDER_CREATED",
                "Đặt hàng thành công: " + orderCode,
                "CLICK_AND_COLLECT".equals(channel)
                        ? ("Đơn giữ hàng " + orderCode + " đã được khóa giữ chỗ 24 giờ tại " + store.getName() + ". Mã nhận hàng: " + pickupCode)
                        : ("Đơn hàng " + orderCode + " đã được ghi nhận và khóa giữ tồn tại " + store.getName() + "."),
                "/my-orders"
        );

        cartRepository.findByUserId(currentUser.getId()).ifPresent(cart ->
                cartItemRepository.deleteByCartIdAndSkuIds(cart.getId(), sortedSkuIds)
        );

        return getOrderDetailInternal(order);
    }

    /**
     * CN 24 Bước 5-6: Tạo Đơn gốc (Parent Order) và các Đơn con (Sub-orders) độc lập gắn với từng showroom.
     */
    private OrderDetailDto placeSplitDeliveryOrdersInternal(
            User currentUser,
            PlaceDeliveryOrderRequest req,
            String paymentMethod,
            String carrierCode,
            ResolvedShippingDestination dest,
            List<SplitCartSuggestionGroupDto> splitGroups,
            List<CheckoutLineDraft> lineDrafts,
            List<Long> sortedSkuIds,
            Map<Long, ProductSku> skuMap,
            Instant now
    ) {
        if (splitGroups == null || splitGroups.size() < 2) {
            throw new AppException(HttpStatus.CONFLICT, "SPLIT_PLAN_UNAVAILABLE",
                    "Không thể lập phương án tách đơn tự động cho giỏ hàng hiện tại.");
        }

        // Khóa dòng Pessimistic Lock trên toàn bộ các kho tham gia theo đúng thứ tự storeId ASC -> skuId ASC chống Deadlock
        List<SplitCartSuggestionGroupDto> orderedGroups = splitGroups.stream()
                .sorted(Comparator.comparing(SplitCartSuggestionGroupDto::getStoreId))
                .toList();

        Map<Long, Store> storeById = new HashMap<>();
        Map<Long, Map<Long, StoreInventory>> lockedInvByStore = new HashMap<>();
        for (SplitCartSuggestionGroupDto grp : orderedGroups) {
            Store st = storeRepository.findById(grp.getStoreId())
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy chi nhánh #" + grp.getStoreId()));
            storeById.put(st.getId(), st);

            List<Long> grpSkus = grp.getAllocatedItems().stream().map(RequestedSkuQty::getSkuId).distinct().sorted().toList();
            Map<Long, StoreInventory> lockedMap = storeInventoryRepository.findByStoreIdAndSkuIdInForUpdate(st.getId(), grpSkus)
                    .stream()
                    .collect(Collectors.toMap(si -> si.getSku().getId(), si -> si));

            for (RequestedSkuQty alloc : grp.getAllocatedItems()) {
                StoreInventory inv = lockedMap.get(alloc.getSkuId());
                if (inv == null || inv.getAvailableQuantity() < alloc.getQuantity()) {
                    throw new AppException(HttpStatus.CONFLICT, "CONCURRENT_STOCK_CONFLICT",
                            "Tồn kho tại " + st.getName() + " vừa biến động. Vui lòng thử lại.");
                }
            }
            lockedInvByStore.put(st.getId(), lockedMap);
        }

        // Định giá toàn bộ các dòng trên Server (Flash Sale + Combo)
        List<PricedLineItem> allPriced = priceLinesServerSide(
                currentUser.getId(), lineDrafts, skuMap, Boolean.TRUE.equals(req.getApplyFlashSale()), now);
        // Gom đơn giá chuẩn hóa theo skuId để phân bổ xuống từng Sub-order
        Map<Long, PricedLineItem> pricedTemplateBySku = new LinkedHashMap<>();
        BigDecimal grandSubtotal = BigDecimal.ZERO;
        BigDecimal grandComboSavings = BigDecimal.ZERO;
        BigDecimal grandVat = BigDecimal.ZERO;

        for (PricedLineItem pl : allPriced) {
            grandSubtotal = grandSubtotal.add(pl.lineTotal());
            grandComboSavings = grandComboSavings.add(pl.comboSavings());
            grandVat = grandVat.add(pl.lineVat());
            pricedTemplateBySku.merge(pl.sku().getId(), pl, (a, b) -> {
                int totalQ = a.quantity() + b.quantity();
                BigDecimal sumLine = a.lineTotal().add(b.lineTotal());
                BigDecimal blendedUnit = sumLine.divide(BigDecimal.valueOf(totalQ), 2, RoundingMode.HALF_UP);
                return new PricedLineItem(
                        a.sku(), totalQ, a.listPrice(), blendedUnit, sumLine,
                        a.comboSavings().add(b.comboSavings()),
                        a.vatRate(), a.lineVat().add(b.lineVat()),
                        a.flashSaleItemId() != null ? a.flashSaleItemId() : b.flashSaleItemId(),
                        a.crossSellComboId() != null ? a.crossSellComboId() : b.crossSellComboId()
                );
            });
        }

        BigDecimal grandShipping = orderedGroups.stream()
                .map(SplitCartSuggestionGroupDto::getEstimatedShippingFee)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        PromotionService.AppliedVoucherResult voucherRes = promotionService.consumeVoucherForOrder(
                currentUser.getId(), req.getVoucherCode(), grandSubtotal, now);
        BigDecimal tierDiscount = loyaltyService.calculateTierDiscountAmount(currentUser, grandSubtotal);
        BigDecimal maxRedeem = grandSubtotal.add(grandShipping)
                .subtract(voucherRes.discountAmount())
                .subtract(tierDiscount)
                .max(BigDecimal.ZERO);
        int reqPts = req.getLoyaltyPointsToRedeem() != null ? req.getLoyaltyPointsToRedeem() : 0;
        LoyaltyService.RedeemResult redeemRes = loyaltyService.redeemPointsForOrder(
                currentUser.getId(), reqPts, req.getLoyaltyOtpCode(), maxRedeem);

        BigDecimal grandLoyaltyDiscount = tierDiscount.add(redeemRes.discountAmount());
        BigDecimal grandTotal = grandSubtotal.add(grandShipping)
                .subtract(voucherRes.discountAmount())
                .subtract(grandLoyaltyDiscount)
                .max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);

        Instant paymentExpiresAt = "VIETQR".equals(paymentMethod)
                ? now.plusSeconds(systemConfigService.getInt("ONLINE_PAYMENT_TIMEOUT_MINUTES", 15) * 60L)
                : null;

        String parentCode = generateUniqueOrderCode("ORD");
        Order parentOrder = orderRepository.save(Order.builder()
                .orderCode(parentCode)
                .isSplitParent(true)
                .orderChannel("DELIVERY")
                .store(null)
                .userId(currentUser.getId())
                .customerName(dest.recipientName)
                .customerPhone(dest.recipientPhone)
                .customerEmail(currentUser.getEmail())
                .shippingProvince(dest.province)
                .shippingDistrict(dest.district)
                .shippingWard(dest.ward)
                .shippingStreetAddress(dest.streetAddress)
                .shippingLatitude(dest.latitude)
                .shippingLongitude(dest.longitude)
                .paymentMethod(paymentMethod)
                .paymentStatus("UNPAID")
                .paymentExpiresAt(paymentExpiresAt)
                .orderStatus("PENDING")
                .subtotalAmount(grandSubtotal)
                .shippingFee(grandShipping)
                .voucherId(voucherRes.voucherId())
                .voucherDiscountAmount(voucherRes.discountAmount())
                .comboDiscountAmount(grandComboSavings)
                .loyaltyPointsRedeemed(redeemRes.redeemedPoints())
                .loyaltyDiscountAmount(grandLoyaltyDiscount)
                .totalVatAmount(grandVat)
                .totalAmount(grandTotal)
                .refundedAmount(BigDecimal.ZERO)
                .requiresVatInvoice(Boolean.TRUE.equals(req.getRequiresVatInvoice()))
                .note(req.getNote())
                .build());

        promotionService.recordVoucherUsage(voucherRes.voucherId(), currentUser.getId(), parentOrder.getId(), voucherRes.discountAmount());
        loyaltyService.recordRedeemTransaction(currentUser.getId(), parentOrder.getId(), parentCode, redeemRes.redeemedPoints(), redeemRes.otpVerified());
        createInitialPaymentTransaction(parentOrder, paymentMethod, grandTotal, paymentExpiresAt);

        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(parentOrder.getId())
                .fromStatus(null)
                .toStatus("PENDING")
                .changedByUserId(currentUser.getId())
                .changeSource("SYSTEM")
                .note("Tạo Đơn gốc tự động tách thành " + orderedGroups.size() + " kiện hàng (Sub-orders) đa chi nhánh")
                .build());

        // Phân bổ tỷ lệ giảm giá chính xác xuống từng Sub-order để SUM(sub.totalAmount) == parent.totalAmount
        BigDecimal allocatedVoucherSoFar = BigDecimal.ZERO;
        BigDecimal allocatedLoyaltySoFar = BigDecimal.ZERO;
        int allocatedPointsSoFar = 0;

        for (int idx = 0; idx < orderedGroups.size(); idx++) {
            SplitCartSuggestionGroupDto grp = orderedGroups.get(idx);
            boolean isLast = (idx == orderedGroups.size() - 1);
            Store subStore = storeById.get(grp.getStoreId());
            Map<Long, StoreInventory> subLockedInv = lockedInvByStore.get(grp.getStoreId());

            List<PricedLineItem> subLines = new ArrayList<>();
            BigDecimal subSubtotal = BigDecimal.ZERO;
            BigDecimal subCombo = BigDecimal.ZERO;
            BigDecimal subVat = BigDecimal.ZERO;

            for (RequestedSkuQty alloc : grp.getAllocatedItems()) {
                PricedLineItem tpl = pricedTemplateBySku.get(alloc.getSkuId());
                BigDecimal lineTotal = tpl.unitPrice().multiply(BigDecimal.valueOf(alloc.getQuantity())).setScale(2, RoundingMode.HALF_UP);
                BigDecimal divisor = BigDecimal.ONE.add(tpl.vatRate().divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
                BigDecimal lineVat = lineTotal.subtract(lineTotal.divide(divisor, 2, RoundingMode.HALF_UP));
                BigDecimal unitComboSav = tpl.quantity() > 0
                        ? tpl.comboSavings().divide(BigDecimal.valueOf(tpl.quantity()), 2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO;
                BigDecimal lineComboSav = unitComboSav.multiply(BigDecimal.valueOf(alloc.getQuantity()));

                subLines.add(new PricedLineItem(
                        tpl.sku(), alloc.getQuantity(), tpl.listPrice(), tpl.unitPrice(), lineTotal,
                        lineComboSav, tpl.vatRate(), lineVat, tpl.flashSaleItemId(), tpl.crossSellComboId()
                ));
                subSubtotal = subSubtotal.add(lineTotal);
                subCombo = subCombo.add(lineComboSav);
                subVat = subVat.add(lineVat);
            }

            BigDecimal subVoucher;
            BigDecimal subLoyalty;
            int subPts;
            if (isLast) {
                subVoucher = voucherRes.discountAmount().subtract(allocatedVoucherSoFar).max(BigDecimal.ZERO);
                subLoyalty = grandLoyaltyDiscount.subtract(allocatedLoyaltySoFar).max(BigDecimal.ZERO);
                subPts = Math.max(0, redeemRes.redeemedPoints() - allocatedPointsSoFar);
            } else if (grandSubtotal.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal ratio = subSubtotal.divide(grandSubtotal, 6, RoundingMode.HALF_UP);
                subVoucher = voucherRes.discountAmount().multiply(ratio).setScale(2, RoundingMode.HALF_UP);
                subLoyalty = grandLoyaltyDiscount.multiply(ratio).setScale(2, RoundingMode.HALF_UP);
                subPts = BigDecimal.valueOf(redeemRes.redeemedPoints()).multiply(ratio).setScale(0, RoundingMode.HALF_UP).intValue();
                allocatedVoucherSoFar = allocatedVoucherSoFar.add(subVoucher);
                allocatedLoyaltySoFar = allocatedLoyaltySoFar.add(subLoyalty);
                allocatedPointsSoFar += subPts;
            } else {
                subVoucher = BigDecimal.ZERO;
                subLoyalty = BigDecimal.ZERO;
                subPts = 0;
            }

            BigDecimal subShip = grp.getEstimatedShippingFee() != null ? grp.getEstimatedShippingFee() : DEFAULT_DELIVERY_SHIPPING_FEE;
            BigDecimal subTotal = subSubtotal.add(subShip).subtract(subVoucher).subtract(subLoyalty).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            String subCode = parentCode + "-S" + (idx + 1);

            Order subOrder = orderRepository.save(Order.builder()
                    .orderCode(subCode)
                    .parentOrderId(parentOrder.getId())
                    .isSplitParent(false)
                    .orderChannel("DELIVERY")
                    .store(subStore)
                    .userId(currentUser.getId())
                    .customerName(dest.recipientName)
                    .customerPhone(dest.recipientPhone)
                    .customerEmail(currentUser.getEmail())
                    .shippingProvince(dest.province)
                    .shippingDistrict(dest.district)
                    .shippingWard(dest.ward)
                    .shippingStreetAddress(dest.streetAddress)
                    .shippingLatitude(dest.latitude)
                    .shippingLongitude(dest.longitude)
                    .distanceKm(BigDecimal.valueOf(grp.getDistanceKm()).setScale(2, RoundingMode.HALF_UP))
                    .paymentMethod(paymentMethod)
                    .paymentStatus("UNPAID")
                    .paymentExpiresAt(paymentExpiresAt)
                    .orderStatus("PENDING")
                    .subtotalAmount(subSubtotal)
                    .shippingFee(subShip)
                    .voucherId(voucherRes.voucherId())
                    .voucherDiscountAmount(subVoucher)
                    .comboDiscountAmount(subCombo)
                    .loyaltyPointsRedeemed(subPts)
                    .loyaltyDiscountAmount(subLoyalty)
                    .totalVatAmount(subVat)
                    .totalAmount(subTotal)
                    .refundedAmount(BigDecimal.ZERO)
                    .requiresVatInvoice(Boolean.TRUE.equals(req.getRequiresVatInvoice()))
                    .note(req.getNote())
                    .build());

            List<OrderItem> savedSubItems = saveOrderItemsAndLockInventory(subOrder, subStore, subLines, subLockedInv, currentUser.getId());
            if (Boolean.TRUE.equals(req.getRequiresVatInvoice())) {
                vatInvoiceService.registerPendingInvoiceForOrder(subOrder, savedSubItems, req.getVatInvoiceInfo());
            }

            paymentTransactionRepository.save(PaymentTransaction.builder()
                    .orderId(subOrder.getId())
                    .transactionCode("TX-" + subCode)
                    .paymentProvider(paymentMethod)
                    .amount(subTotal)
                    .status("PENDING")
                    .expiresAt(paymentExpiresAt)
                    .build());

            orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                    .orderId(subOrder.getId())
                    .fromStatus(null)
                    .toStatus("PENDING")
                    .changedByUserId(currentUser.getId())
                    .changeSource("SYSTEM")
                    .note("Kiện hàng #" + (idx + 1) + "/" + orderedGroups.size() + " phân bổ về " + subStore.getName())
                    .build());
        }

        notificationService.sendUserNotification(
                currentUser.getId(),
                "ORDER_CREATED",
                "Đặt hàng thành công: " + parentCode + " (" + orderedGroups.size() + " kiện hàng)",
                "Đơn hàng " + parentCode + " đã được tự động phân bổ tối ưu thành " + orderedGroups.size() + " kiện giao từ các chi nhánh có sẵn hàng.",
                "/my-orders"
        );

        cartRepository.findByUserId(currentUser.getId()).ifPresent(cart ->
                cartItemRepository.deleteByCartIdAndSkuIds(cart.getId(), sortedSkuIds)
        );

        return getOrderDetailInternal(parentOrder);
    }

    // =========================================================================
    // 3. LỊCH SỬ & CHI TIẾT ĐƠN HÀNG KHÁCH HÀNG + HỦY ĐƠN (CN 14, 15, 24, 25)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<OrderDetailDto> getCustomerOrders(User currentUser, String status, String keyword) {
        storeScopeGuard.requireAuthenticated(currentUser);
        // Chỉ hiển thị danh sách đơn gốc / đơn độc lập ở cấp cao nhất (các Sub-order nằm gọn bên trong trường subOrders của đơn cha)
        List<Order> topLevelOrders = orderRepository.findByUserIdWithStore(currentUser.getId()).stream()
                .filter(o -> o.getParentOrderId() == null)
                .toList();
        return filterAndMapOrders(topLevelOrders, null, status, null, keyword, true);
    }

    @Transactional(readOnly = true)
    public OrderDetailDto getCustomerOrderDetail(User currentUser, String idOrCode) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Order order = resolveOrderByIdOrCode(idOrCode);
        if (!currentUser.getId().equals(order.getUserId())) {
            throw new AppException(HttpStatus.FORBIDDEN, "ORDER_OWNERSHIP_VIOLATION",
                    "Bạn chỉ được phép xem chi tiết đơn hàng của chính mình.");
        }
        return getOrderDetailInternal(order);
    }

    @Transactional
    public OrderDetailDto cancelOrderByCustomer(User currentUser, Long orderId, CancelOrderRequest req) {
        storeScopeGuard.requireAuthenticated(currentUser);
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND",
                        "Không tìm thấy đơn hàng #" + orderId));

        if (!currentUser.getId().equals(order.getUserId())) {
            throw new AppException(HttpStatus.FORBIDDEN, "ORDER_OWNERSHIP_VIOLATION",
                    "Bạn không có quyền hủy đơn hàng của tài khoản khác.");
        }

        // Nếu khách hủy trên Đơn gốc (Parent Order) của đơn tách đa kho
        if (Boolean.TRUE.equals(order.getIsSplitParent())) {
            List<Order> subs = orderRepository.findByParentOrderIdWithStore(order.getId());
            boolean allCancellable = subs.stream().allMatch(s -> CUSTOMER_CANCELLABLE_STATUSES.contains(s.getOrderStatus()));
            if (!allCancellable) {
                throw new AppException(HttpStatus.CONFLICT, "SPLIT_ORDER_PARTIALLY_SHIPPED",
                        "Một số kiện hàng đã được bàn giao vận chuyển nên không thể hủy toàn bộ đơn gốc. Bạn vẫn có thể nhấn hủy riêng từng kiện đang chuẩn bị.");
            }
            for (Order sub : subs) {
                Order lockedSub = orderRepository.findByIdForUpdate(sub.getId()).orElseThrow();
                cancelSingleFulfillmentOrderInternal(lockedSub, currentUser.getId(), "USER", "Khách hủy đơn gốc: " + req.getCancelReason().trim());
            }
            List<OrderItem> emptyItems = List.of();
            promotionService.restorePromotionsOnOrderCancel(order, emptyItems);
            loyaltyService.refundRedeemedPointsOnOrderCancel(order);

            String prevParent = order.getOrderStatus();
            order.setOrderStatus("CANCELLED");
            order.setCancelReason(req.getCancelReason().trim());
            order.setCancelledByUserId(currentUser.getId());
            order.setCancelledAt(Instant.now());
            if ("PAID".equals(order.getPaymentStatus())) {
                order.setPaymentStatus("REFUND_PENDING");
            }
            orderRepository.save(order);
            orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                    .orderId(order.getId())
                    .fromStatus(prevParent)
                    .toStatus("CANCELLED")
                    .changedByUserId(currentUser.getId())
                    .changeSource("USER")
                    .note("Khách hàng hủy toàn bộ đơn gốc. Lý do: " + req.getCancelReason().trim())
                    .build());

            incrementCustomerCancelledCount(currentUser.getId());
            return getOrderDetailInternal(order);
        }

        if (!CUSTOMER_CANCELLABLE_STATUSES.contains(order.getOrderStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "ORDER_CANNOT_BE_CANCELLED",
                    "Không thể hủy đơn hàng khi đơn đã chuyển sang bước vận chuyển hoặc hoàn tất.");
        }

        cancelSingleFulfillmentOrderInternal(order, currentUser.getId(), "USER", "Khách hàng hủy đơn. Lý do: " + req.getCancelReason().trim());
        incrementCustomerCancelledCount(currentUser.getId());

        if (order.getParentOrderId() != null) {
            syncSplitParentOrderState(order.getParentOrderId());
        }

        notificationService.sendUserNotification(
                currentUser.getId(),
                "ORDER_CANCELLED",
                "Đã hủy đơn hàng " + order.getOrderCode(),
                "Đơn hàng " + order.getOrderCode() + " đã được hủy và hoàn trả tồn kho."
                        + ("REFUND_PENDING".equals(order.getPaymentStatus())
                        ? " Yêu cầu hoàn tiền của bạn đã chuyển sang bộ phận Kế toán." : ""),
                "/my-orders"
        );

        return getOrderDetailInternal(order);
    }

    // =========================================================================
    // 4. QUẢN TRỊ & ĐIỀU PHỐI ĐƠN HÀNG (ADMIN TOÀN CHUỖI & STAFF THEO STORE_ID - CN 16, 25, 29)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<OrderDetailDto> getManagedOrders(
            User actor,
            Long requestedStoreId,
            String orderChannel,
            String orderStatus,
            String paymentStatus,
            String keyword
    ) {
        Long effectiveStoreId = storeScopeGuard.resolveEffectiveStoreId(actor, requestedStoreId);
        // Chỉ hiển thị các đơn hàng thực thi xuất kho (is_split_parent = false) để không trùng lặp với các Sub-orders
        List<Order> orders = orderRepository.findAllByOptionalStoreId(effectiveStoreId).stream()
                .filter(o -> !Boolean.TRUE.equals(o.getIsSplitParent()))
                .toList();
        return filterAndMapOrders(orders, orderChannel, orderStatus, paymentStatus, keyword, false);
    }

    @Transactional(readOnly = true)
    public OrderDetailDto getManagedOrderDetail(User actor, Long orderId) {
        Order order = orderRepository.findByIdWithStore(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));
        if (order.getStore() != null) {
            storeScopeGuard.assertCanAccessStore(actor, order.getStore().getId());
        } else {
            storeScopeGuard.requireAdmin(actor);
        }
        return getOrderDetailInternal(order);
    }

    @Transactional
    public OrderDetailDto assignSerialToOrderItem(
            User actor,
            Long orderId,
            Long orderItemId,
            ScanSerialRequest req
    ) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));
        storeScopeGuard.assertCanAccessStore(actor, order.getStore().getId());

        if (!"PREPARING".equals(order.getOrderStatus()) && !"PENDING".equals(order.getOrderStatus()) && !"CONFIRMED".equals(order.getOrderStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "ORDER_NOT_IN_PREPARING",
                    "Chỉ được phép quét gán mã IMEI khi đơn đang ở bước Chuẩn bị hàng (PENDING / PREPARING).");
        }

        if ("PENDING".equals(order.getOrderStatus()) || "CONFIRMED".equals(order.getOrderStatus())) {
            String prev = order.getOrderStatus();
            order.setOrderStatus("PREPARING");
            order.setProcessedByStaffId(actor.getId());
            orderRepository.save(order);
            orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                    .orderId(order.getId())
                    .fromStatus(prev)
                    .toStatus("PREPARING")
                    .changedByUserId(actor.getId())
                    .changeSource(actor.getRole().name())
                    .note("Bắt đầu soạn hàng và quét mã IMEI")
                    .build());
            if (order.getParentOrderId() != null) {
                syncSplitParentOrderState(order.getParentOrderId());
            }
        }

        List<OrderItem> items = orderItemRepository.findByOrderIdWithSku(orderId);
        OrderItem targetItem = items.stream()
                .filter(i -> i.getId().equals(orderItemId))
                .findFirst()
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy dòng sản phẩm #" + orderItemId + " trong đơn hàng."));

        if (!Boolean.TRUE.equals(targetItem.getRequiresSerial())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "ITEM_DOES_NOT_REQUIRE_SERIAL",
                    "Dòng sản phẩm '" + targetItem.getProductNameSnapshot() + "' là phụ kiện/linh kiện không quản lý theo mã IMEI.");
        }

        List<OrderItemSerial> existingSerials = orderItemSerialRepository.findByOrderItemIdWithSerial(orderItemId);
        long activeCount = existingSerials.stream()
                .filter(s -> ACTIVE_SERIAL_STATUSES.contains(s.getSerialStatus()))
                .count();
        if (activeCount >= targetItem.getQuantity()) {
            throw new AppException(HttpStatus.CONFLICT, "SERIAL_QUOTA_FULL",
                    "Dòng sản phẩm này đã quét đủ " + targetItem.getQuantity() + "/" + targetItem.getQuantity() + " mã IMEI hiệu lực.");
        }

        String cleanImei = req.getSerialNumber().trim();
        if (!ImeiValidator.is15Digits(cleanImei)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_FORMAT",
                    "Mã IMEI '" + cleanImei + "' không hợp lệ (bắt buộc gồm đúng 15 chữ số).");
        }

        ProductSerial ps = productSerialRepository.findBySerialNumberForUpdate(cleanImei)
                .orElseThrow(() -> {
                    if (!ImeiValidator.isValidLuhn15(cleanImei)) {
                        return new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_LUHN",
                                "Mã IMEI '" + cleanImei + "' không đúng chuẩn 15 chữ số.");
                    }
                    return new AppException(HttpStatus.NOT_FOUND, "SERIAL_NOT_FOUND",
                            "Mã IMEI '" + cleanImei + "' không tồn tại trong kho hệ thống.");
                });

        if (!ps.getSku().getId().equals(targetItem.getSku().getId())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "SERIAL_SKU_MISMATCH",
                    "Mã IMEI '" + cleanImei + "' thuộc về SKU '" + ps.getSku().getSkuCode()
                            + "', không khớp với SKU đặt mua '" + targetItem.getSku().getSkuCode() + "'.");
        }
        if (!"IN_STOCK".equals(ps.getStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "SERIAL_NOT_AVAILABLE",
                    "Mã IMEI '" + cleanImei + "' hiện đang ở trạng thái '" + ps.getStatus() + "', không sẵn sàng xuất kho.");
        }
        if (!order.getStore().getId().equals(ps.getCurrentStoreId())) {
            throw new AppException(HttpStatus.CONFLICT, "SERIAL_WRONG_STORE",
                    "Mã IMEI '" + cleanImei + "' không nằm tại kho " + order.getStore().getName() + ".");
        }

        ps.setStatus("RESERVED_ORDER");
        productSerialRepository.save(ps);

        orderItemSerialRepository.save(OrderItemSerial.builder()
                .orderId(order.getId())
                .orderItemId(targetItem.getId())
                .serial(ps)
                .serialStatus("RESERVED_ORDER")
                .scannedByStaffId(actor.getId())
                .build());

        return getOrderDetailInternal(order);
    }

    @Transactional
    public OrderDetailDto removeSerialFromOrderItem(
            User actor,
            Long orderId,
            Long orderItemId,
            String serialNumber
    ) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));
        storeScopeGuard.assertCanAccessStore(actor, order.getStore().getId());

        if (!"PREPARING".equals(order.getOrderStatus()) && !"READY_FOR_PICKUP".equals(order.getOrderStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "CANNOT_UNBIND_SERIAL_IN_CURRENT_STATUS",
                    "Chỉ được gỡ mã IMEI quét nhầm khi đơn đang ở trạng thái PREPARING hoặc READY_FOR_PICKUP.");
        }

        ProductSerial ps = productSerialRepository.findBySerialNumberForUpdate(serialNumber.trim())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy mã IMEI: " + serialNumber));

        OrderItemSerial ois = orderItemSerialRepository.findByOrderItemIdAndSerial_Id(orderItemId, ps.getId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Mã IMEI này chưa được gán vào dòng đơn hàng."));

        orderItemSerialRepository.delete(ois);
        ps.setStatus("IN_STOCK");
        ps.setCurrentStoreId(order.getStore().getId());
        productSerialRepository.save(ps);

        return getOrderDetailInternal(order);
    }

    @Transactional
    public OrderDetailDto transitionOrderStatus(User actor, Long orderId, UpdateOrderStatusRequest req) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));
        storeScopeGuard.assertCanAccessStore(actor, order.getStore().getId());

        String current = order.getOrderStatus();
        String target = req.getNextStatus().trim().toUpperCase(Locale.ROOT);
        if ("IN_STORE_POS".equals(order.getOrderChannel()) && !"CANCELLED".equals(target)) {
            throw new AppException(HttpStatus.CONFLICT, "POS_MANUAL_TRANSITION_FORBIDDEN",
                    "Hóa đơn POS thanh toán VietQR chỉ tự động hoàn tất khi nhận được xác nhận Webhook từ SePay, không thể chuyển trạng thái thủ công.");
        }
        if (current.equals(target)) {
            return getOrderDetailInternal(order);
        }

        validateAllowedTransition(current, target, order.getOrderChannel());
        applyStateTransitionInternal(order, target, actor.getId(), actor.getRole().name(), req.getNote());
        return getOrderDetailInternal(order);
    }

    /**
     * Phục vụ Webhook 3PL (CN 41) đồng bộ sang COMPLETED hoặc DELIVERY_FAILED dưới khóa dòng Pessimistic Lock.
     */
    @Transactional
    public void transitionOrderFrom3plWebhook(Order lockedOrder, String targetStatus, String note) {
        if (targetStatus.equals(lockedOrder.getOrderStatus())) {
            return;
        }
        applyStateTransitionInternal(lockedOrder, targetStatus, null, "WEBHOOK_3PL", note);
    }

    @Transactional
    public void assertOrderReadyFor3plPush(Order order) {
        List<OrderItem> orderItems = orderItemRepository.findByOrderIdWithSku(order.getId());
        List<OrderItemSerial> assignedSerials = orderItemSerialRepository.findByOrderIdWithSerial(order.getId());
        assertAllSerialItemsFullyScanned(orderItems, assignedSerials);
    }

    @Transactional
    public OrderDetailDto confirmDeliveryFailedReturnRestock(
            User actor,
            Long orderId,
            ConfirmReturnRestockRequest req
    ) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));
        storeScopeGuard.assertCanAccessStore(actor, order.getStore().getId());

        if (!"DELIVERY_FAILED".equals(order.getOrderStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "ORDER_NOT_DELIVERY_FAILED",
                    "Chức năng xác nhận hoàn kho chỉ áp dụng cho đơn hàng đang ở trạng thái Giao hàng thất bại (DELIVERY_FAILED).");
        }

        List<OrderItemSerial> assignedSerials = orderItemSerialRepository.findByOrderIdWithSerial(orderId);
        Set<String> expectedImeis = assignedSerials.stream()
                .filter(ois -> ACTIVE_SERIAL_STATUSES.contains(ois.getSerialStatus()))
                .map(ois -> ois.getSerial().getSerialNumber())
                .collect(Collectors.toSet());

        if (!expectedImeis.isEmpty()) {
            Set<String> scannedSet = req.getScannedImeis() != null
                    ? req.getScannedImeis().stream()
                        .filter(Objects::nonNull)
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .collect(Collectors.toSet())
                    : Set.of();

            if (!expectedImeis.equals(scannedSet)) {
                throw new AppException(HttpStatus.BAD_REQUEST, "RETURN_IMEI_MISMATCH",
                        "Đối soát hoàn kho chưa khớp: Danh sách mã IMEI thực nhận ("
                                + scannedSet.size() + " mã) chưa khớp hoàn toàn với danh sách IMEI đã xuất giao ("
                                + String.join(", ", expectedImeis) + ").");
            }
        }

        cancelSingleFulfillmentOrderInternal(
                order,
                actor.getId(),
                actor.getRole().name(),
                "Hoàn kho đơn giao thất bại: " + req.getNote().trim()
        );
        if (order.getParentOrderId() != null) {
            syncSplitParentOrderState(order.getParentOrderId());
        }
        return getOrderDetailInternal(order);
    }

    /**
     * Phục vụ Background Cronjobs (CN 30): Hủy tự động đơn quá hạn thanh toán 15p hoặc quá hạn giữ hàng Click & Collect 24h.
     */
    @Transactional
    public boolean cancelExpiredOrderByCronjob(Long orderId, String cronReason) {
        Optional<Order> opt = orderRepository.findByIdForUpdate(orderId);
        if (opt.isEmpty()) return false;
        Order order = opt.get();

        if ("CANCELLED".equals(order.getOrderStatus()) || "COMPLETED".equals(order.getOrderStatus())) {
            return false;
        }
        if (Boolean.TRUE.equals(order.getIsSplitParent())) {
            List<Order> subs = orderRepository.findByParentOrderIdWithStore(order.getId());
            for (Order sub : subs) {
                Order lockedSub = orderRepository.findByIdForUpdate(sub.getId()).orElseThrow();
                if (!"CANCELLED".equals(lockedSub.getOrderStatus()) && !"COMPLETED".equals(lockedSub.getOrderStatus())) {
                    cancelSingleFulfillmentOrderInternal(lockedSub, null, "CRONJOB", cronReason);
                }
            }
            promotionService.restorePromotionsOnOrderCancel(order, List.of());
            loyaltyService.refundRedeemedPointsOnOrderCancel(order);
            String prev = order.getOrderStatus();
            order.setOrderStatus("CANCELLED");
            order.setCancelReason(cronReason);
            order.setCancelledAt(Instant.now());
            if ("PAID".equals(order.getPaymentStatus())) {
                order.setPaymentStatus("REFUND_PENDING");
            }
            orderRepository.save(order);
            orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                    .orderId(order.getId())
                    .fromStatus(prev)
                    .toStatus("CANCELLED")
                    .changeSource("CRONJOB")
                    .note(cronReason)
                    .build());
            return true;
        }

        cancelSingleFulfillmentOrderInternal(order, null, "CRONJOB", cronReason);
        if (order.getParentOrderId() != null) {
            syncSplitParentOrderState(order.getParentOrderId());
        }
        notificationService.sendUserNotification(
                order.getUserId(),
                "ORDER_EXPIRED",
                "Đơn hàng " + order.getOrderCode() + " đã tự động hủy do hết thời hạn giữ chỗ",
                cronReason,
                "/my-orders"
        );
        return true;
    }

    // =========================================================================
    // 5. KẾ TOÁN (ADMIN) ĐỐI SOÁT VIETQR PAID & XỬ LÝ HOÀN TIỀN REFUNDED / PARTIALLY_REFUNDED
    // =========================================================================

    @Transactional
    public OrderDetailDto confirmBankTransferPayment(User adminUser, Long orderId, ConfirmPaymentRequest req) {
        storeScopeGuard.requireAdmin(adminUser);
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));

        if (isClickAndCollectPayAtStore(order)) {
            throw new AppException(
                    HttpStatus.CONFLICT,
                    "MANUAL_BANK_TRANSFER_FORBIDDEN_FOR_METHOD4",
                    "Đơn 'Thanh toán khi đến nhận tại cửa hàng' chỉ tự động ghi nhận chuyển khoản qua SePay Webhook, không cho phép xác nhận chuyển khoản thủ công."
            );
        }
        if ("CANCELLED".equals(order.getOrderStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "ORDER_ALREADY_CANCELLED",
                    "Đơn hàng đã bị hủy, không thể xác nhận thu tiền thông thường.");
        }
        if ("PAID".equals(order.getPaymentStatus())) {
            return getOrderDetailInternal(order);
        }

        Instant now = Instant.now();
        order.setPaymentStatus("PAID");
        order.setActualPaymentMethod("BANK_TRANSFER");
        order.setPaymentConfirmedByUserId(adminUser.getId());
        order.setPaidAt(now);
        orderRepository.save(order);

        if (Boolean.TRUE.equals(order.getIsSplitParent())) {
            for (Order sub : orderRepository.findByParentOrderIdWithStore(order.getId())) {
                Order lockedSub = orderRepository.findByIdForUpdate(sub.getId()).orElseThrow();
                if (!"CANCELLED".equals(lockedSub.getOrderStatus())) {
                    lockedSub.setPaymentStatus("PAID");
                    lockedSub.setActualPaymentMethod("BANK_TRANSFER");
                    lockedSub.setPaymentConfirmedByUserId(adminUser.getId());
                    lockedSub.setPaidAt(now);
                    orderRepository.save(lockedSub);
                }
            }
        }

        PaymentTransaction tx = paymentTransactionRepository.findTopByOrderIdOrderByCreatedAtDescIdDesc(orderId)
                .orElseGet(() -> PaymentTransaction.builder()
                        .orderId(orderId)
                        .transactionCode("TX-" + order.getOrderCode() + "-" + System.currentTimeMillis())
                        .paymentProvider(order.getPaymentMethod())
                        .amount(order.getTotalAmount())
                        .build());
        tx.setStatus("SUCCESS");
        tx.setPaidAt(now);
        if (req.getGatewayTransactionId() != null && !req.getGatewayTransactionId().isBlank()) {
            tx.setGatewayTransactionId(req.getGatewayTransactionId().trim());
        }
        paymentTransactionRepository.save(tx);

        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(order.getId())
                .fromStatus(order.getOrderStatus())
                .toStatus(order.getOrderStatus())
                .changedByUserId(adminUser.getId())
                .changeSource("ADMIN")
                .note("Kế toán xác nhận đã nhận chuyển khoản (PAID)"
                        + (req.getNote() != null && !req.getNote().isBlank() ? ": " + req.getNote().trim() : ""))
                .build());

        if ("COMPLETED".equals(order.getOrderStatus())) {
            int earned = loyaltyService.awardPointsAndRefreshTierOnOrderCompleted(order);
            if (earned > 0) {
                order.setLoyaltyPointsEarned(earned);
                orderRepository.save(order);
            }
            vatInvoiceService.autoIssueIfRequiredOnCompletedOrder(order);
        }

        return getOrderDetailInternal(order);
    }

    @Transactional
    public ConfirmCashPaymentResponse confirmInStoreCashPayment(
            User actor,
            Long orderId,
            ConfirmCashPaymentRequest req
    ) {
        storeScopeGuard.requireStaffOrAdmin(actor);
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));

        if (order.getStore() == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "ORDER_MISSING_STORE",
                    "Đơn hàng không gắn cửa hàng phục vụ tại quầy.");
        }
        storeScopeGuard.assertCanAccessStore(actor, order.getStore().getId());

        if (!isClickAndCollectPayAtStore(order)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "NOT_IN_STORE_PAY_AT_PICKUP_ORDER",
                    "Thao tác xác nhận thu tiền mặt tại quầy chỉ áp dụng cho đơn 'Thanh toán khi đến nhận tại cửa hàng'.");
        }

        if ("PAID".equals(order.getPaymentStatus())) {
            String existingMethodLabel = "BANK_TRANSFER".equals(order.getActualPaymentMethod())
                    ? "Chuyển khoản"
                    : ("CASH".equals(order.getActualPaymentMethod()) ? "Tiền mặt" : "trực tuyến");
            return ConfirmCashPaymentResponse.builder()
                    .alreadyPaid(true)
                    .infoMessage("Đơn " + order.getOrderCode() + " đã được thanh toán (" + existingMethodLabel + ") trước đó. Không ghi nhận thêm lần thu.")
                    .order(getOrderDetailInternal(order))
                    .build();
        }

        Instant now = Instant.now();
        if (isOrderExpiredForPayment(order, now)
                || "REFUND_PENDING".equals(order.getPaymentStatus())
                || "REFUNDED".equals(order.getPaymentStatus())
                || "PARTIALLY_REFUNDED".equals(order.getPaymentStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "ORDER_EXPIRED_OR_CANCELLED",
                    "Đơn hàng đã hủy, hết thời hạn giữ hàng hoặc không còn đủ điều kiện để thu tiền mới.");
        }

        order.setPaymentStatus("PAID");
        order.setActualPaymentMethod("CASH");
        order.setPaymentConfirmedByUserId(actor.getId());
        order.setPaidAt(now);
        orderRepository.save(order);

        PaymentTransaction tx = paymentTransactionRepository
                .findTopByOrderIdOrderByCreatedAtDescIdDesc(orderId)
                .filter(existing -> existing.getGatewayTransactionId() == null && "PENDING".equals(existing.getStatus()))
                .orElseGet(() -> PaymentTransaction.builder()
                        .orderId(orderId)
                        .transactionCode("TX-CASH-" + order.getOrderCode() + "-" + (System.currentTimeMillis() % 1000000))
                        .amount(order.getTotalAmount())
                        .build());
        tx.setPaymentProvider("CASH");
        tx.setAmount(order.getTotalAmount());
        tx.setStatus("SUCCESS");
        tx.setPaidAt(now);
        paymentTransactionRepository.save(tx);

        long expectedVnd = order.getTotalAmount().setScale(0, RoundingMode.HALF_UP).longValue();
        String extraNote = (req != null && req.getNote() != null && !req.getNote().isBlank())
                ? " Ghi chú: " + req.getNote().trim()
                : "";
        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(order.getId())
                .fromStatus(order.getOrderStatus())
                .toStatus(order.getOrderStatus())
                .changedByUserId(actor.getId())
                .changeSource(actor.getRole().name())
                .note("Đã thanh toán – Tiền mặt: " + actor.getFullName() + " xác nhận thu đủ "
                        + String.format("%,d", expectedVnd) + " đ tiền mặt tại quầy." + extraNote)
                .build());

        notificationService.sendUserNotification(
                order.getUserId(),
                "PAYMENT_SUCCESS",
                "Đã xác nhận thanh toán tiền mặt đơn " + order.getOrderCode(),
                "Cửa hàng " + order.getStore().getName() + " đã xác nhận thu đủ "
                        + String.format("%,d", expectedVnd) + "đ tiền mặt tại quầy.",
                "/my-orders"
        );

        return ConfirmCashPaymentResponse.builder()
                .alreadyPaid(false)
                .infoMessage("Đã xác nhận thanh toán tiền mặt cho đơn " + order.getOrderCode() + ".")
                .order(getOrderDetailInternal(order))
                .build();
    }

    @Transactional
    public void cancelExpiredMethod4OrderForLatePayment(Order lockedOrder, String reason) {
        if ("CANCELLED".equals(lockedOrder.getOrderStatus())) {
            return;
        }
        cancelSingleFulfillmentOrderInternal(lockedOrder, null, "CRONJOB", reason);
    }

    @Transactional
    public OrderDetailDto processOrderRefund(User adminUser, Long orderId, ProcessRefundRequest req) {
        storeScopeGuard.requireAdmin(adminUser);
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));

        if (!"REFUND_PENDING".equals(order.getPaymentStatus()) && !"PARTIALLY_REFUNDED".equals(order.getPaymentStatus())) {
            throw new AppException(HttpStatus.CONFLICT, "ORDER_NOT_REFUND_PENDING",
                    "Chỉ các đơn hàng đang ở trạng thái Chờ hoàn tiền (REFUND_PENDING) mới được thực hiện xác nhận hoàn tiền.");
        }

        String refundType = req.getRefundType().trim().toUpperCase(Locale.ROOT);
        BigDecimal previousRefunded = order.getRefundedAmount() != null ? order.getRefundedAmount() : BigDecimal.ZERO;
        BigDecimal refundDelta;

        if ("REFUNDED".equals(refundType)) {
            refundDelta = order.getTotalAmount().subtract(previousRefunded).max(BigDecimal.ZERO);
            order.setPaymentStatus("REFUNDED");
            order.setRefundedAmount(order.getTotalAmount());
        } else if ("PARTIALLY_REFUNDED".equals(refundType)) {
            if (req.getRefundAmount() == null || req.getRefundAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_PARTIAL_REFUND_AMOUNT",
                        "Số tiền hoàn một phần (PARTIALLY_REFUNDED) phải lớn hơn 0.");
            }
            BigDecimal nextTotalRefunded = previousRefunded.add(req.getRefundAmount());
            if (nextTotalRefunded.compareTo(order.getTotalAmount()) >= 0) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_PARTIAL_REFUND_AMOUNT",
                        "Tổng số tiền hoàn một phần không được lớn hơn hoặc bằng tổng giá trị đơn hàng.");
            }
            refundDelta = req.getRefundAmount();
            order.setPaymentStatus("PARTIALLY_REFUNDED");
            order.setRefundedAmount(nextTotalRefunded);
        } else {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_REFUND_TYPE",
                    "Loại hoàn tiền chỉ chấp nhận REFUNDED hoặc PARTIALLY_REFUNDED.");
        }

        orderRepository.save(order);

        if ("COMPLETED".equals(order.getOrderStatus()) || "RETURNED_RMA".equals(order.getOrderStatus())) {
            loyaltyService.revokeProportionalEarnedPointsOnCompletedOrderRefund(order, refundDelta);
        }

        paymentTransactionRepository.save(PaymentTransaction.builder()
                .orderId(order.getId())
                .transactionCode("RF-" + order.getOrderCode() + "-" + (System.currentTimeMillis() % 100000))
                .paymentProvider(order.getPaymentMethod())
                .amount(refundDelta)
                .status("REFUNDED")
                .gatewayTransactionId(req.getBankReferenceCode() != null && !req.getBankReferenceCode().isBlank()
                        ? req.getBankReferenceCode().trim()
                        : null)
                .paidAt(Instant.now())
                .build());

        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(order.getId())
                .fromStatus(order.getOrderStatus())
                .toStatus(order.getOrderStatus())
                .changedByUserId(adminUser.getId())
                .changeSource("ADMIN")
                .note("Kế toán xác nhận " + refundType + " số tiền " + refundDelta.toPlainString() + "đ. Ghi chú: " + req.getNote().trim())
                .build());

        if (order.getParentOrderId() != null) {
            syncSplitParentOrderState(order.getParentOrderId());
        }

        notificationService.sendUserNotification(
                order.getUserId(),
                "ORDER_REFUNDED",
                "Đã hoàn tiền đơn hàng " + order.getOrderCode(),
                "Bộ phận Kế toán đã hoàn trả " + refundDelta.setScale(0, RoundingMode.HALF_UP).toPlainString() + "đ cho đơn hàng " + order.getOrderCode() + ".",
                "/my-orders"
        );

        return getOrderDetailInternal(order);
    }

    // =========================================================================
    // INTERNAL TRANSITION, RELEASE & SPLIT-SYNC HELPERS
    // =========================================================================

    private void applyStateTransitionInternal(
            Order order,
            String target,
            Long actorUserId,
            String changeSource,
            String note
    ) {
        String current = order.getOrderStatus();
        List<OrderItem> orderItems = orderItemRepository.findByOrderIdWithSku(order.getId());
        List<OrderItemSerial> assignedSerials = orderItemSerialRepository.findByOrderIdWithSerial(order.getId());

        if (Set.of("SHIPPING", "READY_FOR_PICKUP", "COMPLETED").contains(target)) {
            assertAllSerialItemsFullyScanned(orderItems, assignedSerials);
        }

        Instant now = Instant.now();
        if (actorUserId != null) {
            order.setProcessedByStaffId(actorUserId);
        }

        if ("PREPARING".equals(target)) {
            order.setOrderStatus("PREPARING");
        } else if ("READY_FOR_PICKUP".equals(target)) {
            order.setOrderStatus("READY_FOR_PICKUP");
            notificationService.sendUserNotification(
                    order.getUserId(),
                    "READY_FOR_PICKUP",
                    "Sản phẩm đã sẵn sàng tại cửa hàng: " + order.getOrderCode(),
                    "Mời bạn mang mã nhận hàng " + (order.getPickupCode() != null ? order.getPickupCode() : order.getOrderCode())
                            + " đến " + order.getStore().getName() + " để kiểm tra và nhận máy.",
                    "/my-orders"
            );
        } else if ("SHIPPING".equals(target)) {
            order.setOrderStatus("SHIPPING");
            for (OrderItemSerial ois : assignedSerials) {
                if ("RESERVED_ORDER".equals(ois.getSerialStatus())) {
                    ois.setSerialStatus("SHIPPING_WITH_ORDER");
                    orderItemSerialRepository.save(ois);
                    ProductSerial ps = ois.getSerial();
                    ps.setStatus("SHIPPING_WITH_ORDER");
                    productSerialRepository.save(ps);
                }
            }
            notificationService.sendUserNotification(
                    order.getUserId(),
                    "ORDER_SHIPPING",
                    "Đơn hàng " + order.getOrderCode() + " đang được giao đến bạn",
                    "Kiện hàng đã được bàn giao cho đơn vị vận chuyển.",
                    "/my-orders"
            );
        } else if ("DELIVERY_FAILED".equals(target)) {
            // CN 16, CN 29, CN 41: Vẫn giữ nguyên khóa reserved_quantity và giữ N mã IMEI ở trạng thái SHIPPING_WITH_ORDER chờ hoàn kho
            order.setOrderStatus("DELIVERY_FAILED");
        } else if ("COMPLETED".equals(target)) {
            if (isClickAndCollectPayAtStore(order) && !"PAID".equals(order.getPaymentStatus())) {
                throw new AppException(
                        HttpStatus.CONFLICT,
                        "PAYMENT_REQUIRED_BEFORE_PICKUP_HANDOVER",
                        "Đơn nhận tại cửa hàng chưa được thanh toán. Vui lòng thu tiền mặt qua nút 'Xác nhận đã thanh toán' hoặc chờ khách quét mã QR chuyển khoản trước khi bàn giao máy."
                );
            }
            List<Long> sortedSkuIds = orderItems.stream().map(oi -> oi.getSku().getId()).distinct().sorted().toList();
            Map<Long, StoreInventory> lockedInvMap = storeInventoryRepository
                    .findByStoreIdAndSkuIdInForUpdate(order.getStore().getId(), sortedSkuIds)
                    .stream()
                    .collect(Collectors.toMap(si -> si.getSku().getId(), si -> si));

            for (OrderItem item : orderItems) {
                StoreInventory inv = lockedInvMap.get(item.getSku().getId());
                if (inv == null || inv.getQuantity() < item.getQuantity() || inv.getReservedQuantity() < item.getQuantity()) {
                    throw new AppException(HttpStatus.CONFLICT, "INVENTORY_DEDUCT_CONFLICT",
                            "Dữ liệu tồn kho của SKU " + item.getSku().getSkuCode() + " không nhất quán để xuất tất toán.");
                }
                int nextQty = inv.getQuantity() - item.getQuantity();
                int nextReserved = inv.getReservedQuantity() - item.getQuantity();
                inv.setQuantity(nextQty);
                inv.setReservedQuantity(nextReserved);
                storeInventoryRepository.save(inv);

                inventoryTransactionRepository.save(InventoryTransaction.builder()
                        .store(order.getStore())
                        .sku(item.getSku())
                        .transactionType("ORDER_FULFILL_DEDUCT")
                        .quantityChange(-item.getQuantity())
                        .reservedChange(-item.getQuantity())
                        .transferHoldChange(0)
                        .quantityAfter(nextQty)
                        .reservedAfter(nextReserved)
                        .referenceType("ORDER")
                        .referenceId(order.getId())
                        .performedByUserId(actorUserId)
                        .note("Hoàn tất xuất giao đơn " + order.getOrderCode())
                        .build());
            }

            for (OrderItemSerial ois : assignedSerials) {
                if (!ACTIVE_SERIAL_STATUSES.contains(ois.getSerialStatus())) continue;
                ois.setSerialStatus("SOLD");
                orderItemSerialRepository.save(ois);

                ProductSerial ps = ois.getSerial();
                short wMonths = ps.getSku().getProduct().getWarrantyMonths() != null
                        ? ps.getSku().getProduct().getWarrantyMonths()
                        : 12;
                ZonedDateTime activatedZdt = now.atZone(ZoneId.of("Asia/Ho_Chi_Minh"));
                Instant expiresAt = activatedZdt.plusMonths(wMonths).toInstant();

                ps.setStatus("SOLD");
                ps.setCurrentStoreId(null);
                ps.setSoldStoreId(order.getStore().getId());
                ps.setSoldToUserId(order.getUserId());
                ps.setCustomerPhone(order.getCustomerPhone());
                ps.setCustomerName(order.getCustomerName());
                ps.setSoldAt(now);
                ps.setWarrantyMonths(wMonths);
                ps.setWarrantyActivatedAt(now);
                ps.setWarrantyExpiresAt(expiresAt);
                ps.setWarrantyStatus("ACTIVE");
                productSerialRepository.save(ps);
            }

            order.setOrderStatus("COMPLETED");
            order.setCompletedAt(now);
            if (!"PAID".equals(order.getPaymentStatus())) {
                order.setPaymentStatus("PAID");
                order.setPaidAt(now);
                if (order.getActualPaymentMethod() == null) {
                    order.setActualPaymentMethod("COD".equals(order.getPaymentMethod()) ? "CASH" : order.getPaymentMethod());
                }
                paymentTransactionRepository.findTopByOrderIdOrderByCreatedAtDescIdDesc(order.getId())
                        .ifPresent(tx -> {
                            tx.setStatus("SUCCESS");
                            tx.setPaidAt(now);
                            paymentTransactionRepository.save(tx);
                        });
            }
            orderRepository.save(order);

            // CN 43: Tích điểm 1% & nâng hạng thẻ thành viên + CN 42: Phát hành tự động Hóa đơn điện tử VAT
            int earnedPts = loyaltyService.awardPointsAndRefreshTierOnOrderCompleted(order);
            if (earnedPts > 0) {
                order.setLoyaltyPointsEarned(earnedPts);
                orderRepository.save(order);
            }
            vatInvoiceService.autoIssueIfRequiredOnCompletedOrder(order);

            notificationService.sendUserNotification(
                    order.getUserId(),
                    "ORDER_COMPLETED",
                    "Giao hàng thành công: " + order.getOrderCode(),
                    "Đơn hàng " + order.getOrderCode() + " đã hoàn tất và kích hoạt bảo hành điện tử."
                            + (earnedPts > 0 ? " Bạn nhận được +" + earnedPts + " điểm thưởng thành viên." : ""),
                    "/my-orders"
            );
        } else if ("CANCELLED".equals(target)) {
            cancelSingleFulfillmentOrderInternal(
                    order,
                    actorUserId,
                    changeSource,
                    note != null && !note.isBlank() ? note.trim() : "Hủy bởi quản trị viên / cửa hàng"
            );
            if (order.getParentOrderId() != null) {
                syncSplitParentOrderState(order.getParentOrderId());
            }
            return;
        }

        orderRepository.save(order);

        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(order.getId())
                .fromStatus(current)
                .toStatus(target)
                .changedByUserId(actorUserId)
                .changeSource(changeSource)
                .note(note != null && !note.isBlank()
                        ? note.trim()
                        : ("Chuyển trạng thái đơn từ " + current + " sang " + target))
                .build());

        if (order.getParentOrderId() != null) {
            syncSplitParentOrderState(order.getParentOrderId());
        }
    }

    private void cancelSingleFulfillmentOrderInternal(
            Order order,
            Long actorUserId,
            String changeSource,
            String reasonNote
    ) {
        String prevStatus = order.getOrderStatus();
        List<OrderItem> items = orderItemRepository.findByOrderIdWithSku(order.getId());
        releaseOrderStockAndSerials(order, items, actorUserId, reasonNote);

        // Hoàn suất Flash Sale & hoàn lượt Voucher/Loyalty (nếu là đơn độc lập; với Sub-order chỉ hoàn Flash Sale của Sub-order)
        promotionService.restorePromotionsOnOrderCancel(order, items);
        if (order.getParentOrderId() == null) {
            loyaltyService.refundRedeemedPointsOnOrderCancel(order);
        }

        order.setOrderStatus("CANCELLED");
        order.setCancelReason(reasonNote.length() > 250 ? reasonNote.substring(0, 250) : reasonNote);
        order.setCancelledByUserId(actorUserId);
        order.setCancelledAt(Instant.now());
        if ("PAID".equals(order.getPaymentStatus())) {
            order.setPaymentStatus("REFUND_PENDING");
        }
        orderRepository.save(order);

        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(order.getId())
                .fromStatus(prevStatus)
                .toStatus("CANCELLED")
                .changedByUserId(actorUserId)
                .changeSource(changeSource)
                .note(reasonNote + ("REFUND_PENDING".equals(order.getPaymentStatus()) ? " (Chuyển Chờ hoàn tiền REFUND_PENDING)" : ""))
                .build());
    }

    public void syncSplitParentOrderState(Long parentOrderId) {
        if (parentOrderId == null) return;
        Order parent = orderRepository.findByIdForUpdate(parentOrderId).orElse(null);
        if (parent == null || !Boolean.TRUE.equals(parent.getIsSplitParent())) return;

        List<Order> subs = orderRepository.findByParentOrderIdWithStore(parentOrderId);
        if (subs.isEmpty()) return;

        boolean allCompleted = subs.stream().allMatch(s -> "COMPLETED".equals(s.getOrderStatus()));
        boolean allCancelled = subs.stream().allMatch(s -> "CANCELLED".equals(s.getOrderStatus()));
        boolean anyCompleted = subs.stream().anyMatch(s -> "COMPLETED".equals(s.getOrderStatus()));
        boolean anyCancelled = subs.stream().anyMatch(s -> "CANCELLED".equals(s.getOrderStatus()));
        boolean anyShipping = subs.stream().anyMatch(s -> "SHIPPING".equals(s.getOrderStatus()));
        boolean anyPreparing = subs.stream().anyMatch(s -> "PREPARING".equals(s.getOrderStatus()));

        if (allCompleted) {
            parent.setOrderStatus("COMPLETED");
            parent.setCompletedAt(Instant.now());
            parent.setPaymentStatus("PAID");
            if (parent.getPaidAt() == null) parent.setPaidAt(Instant.now());
        } else if (allCancelled) {
            parent.setOrderStatus("CANCELLED");
            parent.setCancelledAt(Instant.now());
            promotionService.restorePromotionsOnOrderCancel(parent, List.of());
            loyaltyService.refundRedeemedPointsOnOrderCancel(parent);
            if ("PAID".equals(parent.getPaymentStatus())) {
                parent.setPaymentStatus("REFUND_PENDING");
            }
        } else if (anyCompleted && anyCancelled && subs.stream().allMatch(s -> Set.of("COMPLETED", "CANCELLED").contains(s.getOrderStatus()))) {
            parent.setOrderStatus("COMPLETED");
            parent.setCompletedAt(Instant.now());
        } else if (anyShipping) {
            parent.setOrderStatus("SHIPPING");
        } else if (anyPreparing) {
            parent.setOrderStatus("PREPARING");
        }

        // Đồng bộ tổng tiền hoàn trên đơn cha nếu có 1 Sub-order đã được Kế toán hoàn tiền (PARTIALLY_REFUNDED)
        BigDecimal sumRefundedSubs = subs.stream()
                .map(s -> s.getRefundedAmount() != null ? s.getRefundedAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        parent.setRefundedAmount(sumRefundedSubs);
        if (subs.stream().anyMatch(s -> "REFUND_PENDING".equals(s.getPaymentStatus()))) {
            parent.setPaymentStatus("REFUND_PENDING");
        } else if (sumRefundedSubs.compareTo(BigDecimal.ZERO) > 0 && sumRefundedSubs.compareTo(parent.getTotalAmount()) < 0) {
            parent.setPaymentStatus("PARTIALLY_REFUNDED");
        } else if (sumRefundedSubs.compareTo(parent.getTotalAmount()) >= 0 && parent.getTotalAmount().compareTo(BigDecimal.ZERO) > 0) {
            parent.setPaymentStatus("REFUNDED");
        }

        int sumEarnedPts = subs.stream().mapToInt(s -> s.getLoyaltyPointsEarned() != null ? s.getLoyaltyPointsEarned() : 0).sum();
        parent.setLoyaltyPointsEarned(sumEarnedPts);

        orderRepository.save(parent);
    }

    private List<PricedLineItem> priceLinesServerSide(
            Long userId,
            List<CheckoutLineDraft> drafts,
            Map<Long, ProductSku> skuMap,
            boolean applyFlashSale,
            Instant now
    ) {
        Set<Long> mainProductIdsInOrder = drafts.stream()
                .map(d -> skuMap.get(d.skuId()).getProduct().getId())
                .collect(Collectors.toSet());

        Set<Long> comboIds = drafts.stream()
                .map(CheckoutLineDraft::crossSellComboId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, CrossSellCombo> comboMap = comboIds.isEmpty()
                ? Map.of()
                : crossSellComboRepository.findByIdInWithCompanion(comboIds).stream()
                        .collect(Collectors.toMap(CrossSellCombo::getId, c -> c));

        List<PricedLineItem> priced = new ArrayList<>();
        for (CheckoutLineDraft d : drafts) {
            ProductSku sku = skuMap.get(d.skuId());
            Product prod = sku.getProduct();
            int qty = d.quantity();
            BigDecimal regularPrice = sku.getSalePrice();
            BigDecimal listPrice = sku.getListPrice().compareTo(regularPrice) > 0 ? sku.getListPrice() : regularPrice;

            BigDecimal unitPrice = regularPrice;
            BigDecimal lineTotal;
            BigDecimal comboSavings = BigDecimal.ZERO;
            Long flashSaleItemId = null;
            Long appliedComboId = null;

            if (d.crossSellComboId() != null) {
                CrossSellCombo combo = comboMap.get(d.crossSellComboId());
                if (combo != null && Boolean.TRUE.equals(combo.getIsActive())
                        && combo.getCompanionSku().getId().equals(sku.getId())
                        && mainProductIdsInOrder.contains(combo.getMainProductId())) {
                    BigDecimal comboUnit = CartService.computeComboUnitPrice(regularPrice, combo);
                    int eligibleQty = Math.min(qty, Math.max(1, combo.getMaxQuantityPerOrder()));
                    int normalQty = qty - eligibleQty;
                    lineTotal = comboUnit.multiply(BigDecimal.valueOf(eligibleQty))
                            .add(regularPrice.multiply(BigDecimal.valueOf(normalQty)))
                            .setScale(2, RoundingMode.HALF_UP);
                    comboSavings = regularPrice.multiply(BigDecimal.valueOf(qty)).subtract(lineTotal).max(BigDecimal.ZERO);
                    unitPrice = eligibleQty == qty
                            ? comboUnit
                            : lineTotal.divide(BigDecimal.valueOf(qty), 2, RoundingMode.HALF_UP);
                    appliedComboId = combo.getId();
                } else {
                    lineTotal = regularPrice.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
                }
            } else if (applyFlashSale) {
                PromotionService.AllocatedFlashPrice flashAlloc = promotionService.tryConsumeFlashSaleForSku(userId, sku, qty, now);
                flashSaleItemId = flashAlloc.flashSaleItemId();
                unitPrice = flashAlloc.effectiveUnitPrice();
                lineTotal = unitPrice.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
            } else {
                lineTotal = regularPrice.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
            }

            BigDecimal vatRate = prod.getVatRate() != null ? prod.getVatRate() : new BigDecimal("10.00");
            BigDecimal divisor = BigDecimal.ONE.add(vatRate.divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
            BigDecimal lineVat = lineTotal.subtract(lineTotal.divide(divisor, 2, RoundingMode.HALF_UP));

            priced.add(new PricedLineItem(
                    sku, qty, listPrice, unitPrice, lineTotal, comboSavings, vatRate, lineVat, flashSaleItemId, appliedComboId
            ));
        }
        return priced;
    }

    private List<OrderItem> saveOrderItemsAndLockInventory(
            Order order,
            Store store,
            List<PricedLineItem> pricedLines,
            Map<Long, StoreInventory> lockedInvBySku,
            Long actorUserId
    ) {
        List<OrderItem> savedItems = new ArrayList<>();
        // Gộp cộng dồn số lượng giữ tồn theo từng SKU trong trường hợp cùng 1 SKU có dòng thường và dòng combo
        Map<Long, Integer> totalReserveBySku = new LinkedHashMap<>();

        for (PricedLineItem pl : pricedLines) {
            ProductSku sku = pl.sku();
            Product prod = sku.getProduct();
            OrderItem saved = orderItemRepository.save(OrderItem.builder()
                    .orderId(order.getId())
                    .sku(sku)
                    .productNameSnapshot(prod.getName())
                    .skuNameSnapshot(sku.getName())
                    .skuCodeSnapshot(sku.getSkuCode())
                    .variantAttributesSnapshot(sku.getVariantAttributes() != null
                            ? new HashMap<>(sku.getVariantAttributes())
                            : new HashMap<>())
                    .thumbnailUrlSnapshot(sku.getThumbnailUrl() != null ? sku.getThumbnailUrl() : prod.getThumbnailUrl())
                    .requiresSerial(prod.getRequiresSerial())
                    .quantity(pl.quantity())
                    .listPrice(pl.listPrice())
                    .unitPrice(pl.unitPrice())
                    .discountAmount(pl.listPrice().multiply(BigDecimal.valueOf(pl.quantity())).subtract(pl.lineTotal()).max(BigDecimal.ZERO))
                    .vatRate(pl.vatRate())
                    .vatAmount(pl.lineVat())
                    .lineTotalAmount(pl.lineTotal())
                    .flashSaleItemId(pl.flashSaleItemId())
                    .crossSellComboId(pl.crossSellComboId())
                    .build());
            savedItems.add(saved);
            totalReserveBySku.merge(sku.getId(), pl.quantity(), Integer::sum);
        }

        for (Map.Entry<Long, Integer> entry : totalReserveBySku.entrySet()) {
            StoreInventory inv = lockedInvBySku.get(entry.getKey());
            int qty = entry.getValue();
            int nextReserved = inv.getReservedQuantity() + qty;
            inv.setReservedQuantity(nextReserved);
            storeInventoryRepository.save(inv);

            inventoryTransactionRepository.save(InventoryTransaction.builder()
                    .store(store)
                    .sku(inv.getSku())
                    .transactionType("ORDER_RESERVE")
                    .quantityChange(0)
                    .reservedChange(qty)
                    .transferHoldChange(0)
                    .quantityAfter(inv.getQuantity())
                    .reservedAfter(nextReserved)
                    .referenceType("ORDER")
                    .referenceId(order.getId())
                    .performedByUserId(actorUserId)
                    .note("Khóa giữ tồn đơn hàng " + order.getOrderCode())
                    .build());
        }
        return savedItems;
    }

    private void createInitialPaymentTransaction(
            Order order,
            String paymentMethod,
            BigDecimal totalAmount,
            Instant expiresAt
    ) {
        String vietqrUrl = null;
        String bankAcc = null;
        String transferContent = null;
        if ("VIETQR".equals(paymentMethod)) {
            vietqrUrl = buildVietQrImageUrl(totalAmount, order.getOrderCode());
            bankAcc = vietqrAccountNo;
            transferContent = order.getOrderCode();
        }

        paymentTransactionRepository.save(PaymentTransaction.builder()
                .orderId(order.getId())
                .transactionCode("TX-" + order.getOrderCode())
                .paymentProvider(paymentMethod)
                .amount(totalAmount)
                .status("PENDING")
                .vietqrString(vietqrUrl)
                .bankAccountNo(bankAcc)
                .transferContent(transferContent)
                .expiresAt(expiresAt)
                .build());
    }

    /**
     * CN 26 Bước 8-9: Xử lý tiền chuyển khoản SePay VietQR về muộn sau khi đơn đã bị Cronjob hủy quá hạn 15 phút:
     * - Nhánh A: Kho vẫn còn đủ available_quantity -> Khôi phục đơn về PENDING + PAID (BANK_TRANSFER) và khóa giữ lại reserved_quantity.
     * - Nhánh B: Kho đã hết hàng -> Giữ CANCELLED, chuyển REFUND_PENDING và gửi cảnh báo hoàn tiền khẩn cấp cho Admin.
     */
    @Transactional
    public boolean tryRecoverCancelledOrderOnLatePayment(
            Order lockedOrder,
            String provider,
            String gatewayTxId,
            Instant now
    ) {
        List<Order> fulfillmentTargets = Boolean.TRUE.equals(lockedOrder.getIsSplitParent())
                ? orderRepository.findByParentOrderIdWithStore(lockedOrder.getId()).stream()
                        .sorted(Comparator.comparing(o -> o.getStore().getId()))
                        .toList()
                : List.of(lockedOrder);

        // Khóa Pessimistic Lock trên tồn kho của tất cả chi nhánh liên quan theo thứ tự cố định
        Map<Long, List<OrderItem>> itemsByTargetId = new HashMap<>();
        Map<Long, Map<Long, StoreInventory>> lockedInvByTargetId = new HashMap<>();
        boolean allStockAvailable = true;

        for (Order target : fulfillmentTargets) {
            if (target.getStore() == null) {
                allStockAvailable = false;
                break;
            }
            List<OrderItem> tItems = orderItemRepository.findByOrderIdWithSku(target.getId());
            itemsByTargetId.put(target.getId(), tItems);

            Map<Long, Integer> reqBySku = new LinkedHashMap<>();
            for (OrderItem oi : tItems) {
                reqBySku.merge(oi.getSku().getId(), oi.getQuantity(), Integer::sum);
            }
            List<Long> sortedSkus = reqBySku.keySet().stream().sorted().toList();
            Map<Long, StoreInventory> invMap = storeInventoryRepository
                    .findByStoreIdAndSkuIdInForUpdate(target.getStore().getId(), sortedSkus)
                    .stream()
                    .collect(Collectors.toMap(si -> si.getSku().getId(), si -> si));
            lockedInvByTargetId.put(target.getId(), invMap);

            for (Long skuId : sortedSkus) {
                StoreInventory inv = invMap.get(skuId);
                if (inv == null || inv.getAvailableQuantity() < reqBySku.get(skuId)) {
                    allStockAvailable = false;
                    break;
                }
            }
            if (!allStockAvailable) break;
        }

        if (allStockAvailable) {
            // NHÁNH A (CN 26 Bước 8): Kho vẫn còn đủ available_quantity -> Khôi phục đơn về PENDING, cập nhật PAID & khóa giữ lại reserved_quantity!
            for (Order target : fulfillmentTargets) {
                Order lockedTarget = target.getId().equals(lockedOrder.getId())
                        ? lockedOrder
                        : orderRepository.findByIdForUpdate(target.getId()).orElseThrow();
                Map<Long, StoreInventory> invMap = lockedInvByTargetId.get(target.getId());
                Map<Long, Integer> reqBySku = new LinkedHashMap<>();
                for (OrderItem oi : itemsByTargetId.get(target.getId())) {
                    reqBySku.merge(oi.getSku().getId(), oi.getQuantity(), Integer::sum);
                }

                for (Map.Entry<Long, Integer> e : reqBySku.entrySet()) {
                    StoreInventory inv = invMap.get(e.getKey());
                    int nextRes = inv.getReservedQuantity() + e.getValue();
                    inv.setReservedQuantity(nextRes);
                    storeInventoryRepository.save(inv);

                    inventoryTransactionRepository.save(InventoryTransaction.builder()
                            .store(lockedTarget.getStore())
                            .sku(inv.getSku())
                            .transactionType("ORDER_RESERVE")
                            .quantityChange(0)
                            .reservedChange(e.getValue())
                            .transferHoldChange(0)
                            .quantityAfter(inv.getQuantity())
                            .reservedAfter(nextRes)
                            .referenceType("ORDER")
                            .referenceId(lockedTarget.getId())
                            .note("Khôi phục giữ tồn do Tiền về muộn qua SePay (" + gatewayTxId + ")")
                            .build());
                }

                String resolvedActualMethod = ("SEPAY".equalsIgnoreCase(provider) || "VIETQR".equalsIgnoreCase(provider))
                        ? "BANK_TRANSFER"
                        : provider;
                lockedTarget.setOrderStatus("PENDING");
                lockedTarget.setPaymentStatus("PAID");
                lockedTarget.setActualPaymentMethod(resolvedActualMethod);
                lockedTarget.setPaidAt(now);
                lockedTarget.setCancelReason(null);
                lockedTarget.setCancelledAt(null);
                orderRepository.save(lockedTarget);

                orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                        .orderId(lockedTarget.getId())
                        .fromStatus("CANCELLED")
                        .toStatus("PENDING")
                        .changeSource("SEPAY_WEBHOOK")
                        .note("Tiền về muộn qua " + provider + " (" + gatewayTxId + "): Kho còn đủ hàng -> Tự động khôi phục đơn sang PENDING & PAID")
                        .build());
            }

            if (Boolean.TRUE.equals(lockedOrder.getIsSplitParent())) {
                String resolvedActualMethod = ("SEPAY".equalsIgnoreCase(provider) || "VIETQR".equalsIgnoreCase(provider))
                        ? "BANK_TRANSFER"
                        : provider;
                lockedOrder.setOrderStatus("PENDING");
                lockedOrder.setPaymentStatus("PAID");
                lockedOrder.setActualPaymentMethod(resolvedActualMethod);
                lockedOrder.setPaidAt(now);
                lockedOrder.setCancelReason(null);
                lockedOrder.setCancelledAt(null);
                orderRepository.save(lockedOrder);
            }

            notificationService.sendUserNotification(
                    lockedOrder.getUserId(),
                    "LATE_PAYMENT_RECOVERED",
                    "Đã khôi phục đơn hàng " + lockedOrder.getOrderCode() + " sau khi nhận thanh toán",
                    "Hệ thống nhận được thanh toán muộn và đã tự động giữ lại sản phẩm để tiếp tục phục vụ bạn.",
                    "/my-orders"
            );
            return true;
        }

        // NHÁNH B (CN 26 Bước 9): Kho đã hết hàng -> Giữ nguyên CANCELLED, chuyển REFUND_PENDING & cảnh báo khẩn cấp cho Admin (Kế toán)!
        lockedOrder.setPaymentStatus("REFUND_PENDING");
        lockedOrder.setPaidAt(now);
        orderRepository.save(lockedOrder);

        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(lockedOrder.getId())
                .fromStatus("CANCELLED")
                .toStatus("CANCELLED")
                .changeSource("SEPAY_WEBHOOK")
                .note("Tiền về muộn qua " + provider + " (" + gatewayTxId + ") nhưng kho vừa hết hàng -> Giữ CANCELLED & chuyển REFUND_PENDING chờ Kế toán hoàn tiền khẩn cấp")
                .build());

        notificationService.sendUserNotification(
                lockedOrder.getUserId(),
                "LATE_PAYMENT_REFUND_PENDING",
                "Thông báo hoàn tiền đơn hàng " + lockedOrder.getOrderCode(),
                "Giao dịch thanh toán của bạn đến sau khi đơn hết hạn giữ chỗ và sản phẩm vừa hết tồn kho. Bộ phận Kế toán đã nhận cảnh báo ưu tiên để hoàn tiền ngay cho bạn.",
                "/my-orders"
        );

        for (User admin : userRepository.findByRoleInOrderByIdAsc(List.of(Role.ADMIN))) {
            notificationService.sendUserNotification(
                    admin.getId(),
                    "URGENT_LATE_PAYMENT_REFUND",
                    "[KHẨN CẤP] Hoàn tiền giao dịch về muộn: " + lockedOrder.getOrderCode(),
                    "Đơn " + lockedOrder.getOrderCode() + " nhận tiền chuyển khoản muộn (" + gatewayTxId + ") nhưng kho đã hết hàng. Đã chuyển REFUND_PENDING.",
                    "/admin/orders"
            );
        }
        return false;
    }

    private void releaseOrderStockAndSerials(Order order, List<OrderItem> items, Long actorUserId, String reasonNote) {
        List<OrderItemSerial> boundSerials = orderItemSerialRepository.findByOrderIdWithSerial(order.getId());

        if (!boundSerials.isEmpty()) {
            List<String> serialNums = boundSerials.stream()
                    .map(ois -> ois.getSerial().getSerialNumber())
                    .toList();
            List<ProductSerial> lockedSerials = productSerialRepository.findBySerialNumberInForUpdate(serialNums);
            for (ProductSerial ps : lockedSerials) {
                if ("RESERVED_ORDER".equals(ps.getStatus()) || "SHIPPING_WITH_ORDER".equals(ps.getStatus())) {
                    ps.setStatus("IN_STOCK");
                    ps.setCurrentStoreId(order.getStore().getId());
                    productSerialRepository.save(ps);
                }
            }
            orderItemSerialRepository.deleteByOrderId(order.getId());
        }

        Map<Long, Integer> totalQtyBySku = new LinkedHashMap<>();
        for (OrderItem oi : items) {
            totalQtyBySku.merge(oi.getSku().getId(), oi.getQuantity(), Integer::sum);
        }
        List<Long> sortedSkuIds = totalQtyBySku.keySet().stream().sorted().toList();

        if (!sortedSkuIds.isEmpty() && order.getStore() != null) {
            Map<Long, StoreInventory> lockedInv = storeInventoryRepository
                    .findByStoreIdAndSkuIdInForUpdate(order.getStore().getId(), sortedSkuIds)
                    .stream()
                    .collect(Collectors.toMap(si -> si.getSku().getId(), si -> si));

            for (Long skuId : sortedSkuIds) {
                StoreInventory inv = lockedInv.get(skuId);
                int releaseQty = totalQtyBySku.get(skuId);
                if (inv != null && inv.getReservedQuantity() >= releaseQty) {
                    int nextReserved = inv.getReservedQuantity() - releaseQty;
                    inv.setReservedQuantity(nextReserved);
                    storeInventoryRepository.save(inv);

                    inventoryTransactionRepository.save(InventoryTransaction.builder()
                            .store(order.getStore())
                            .sku(inv.getSku())
                            .transactionType("ORDER_RELEASE_RESERVE")
                            .quantityChange(0)
                            .reservedChange(-releaseQty)
                            .transferHoldChange(0)
                            .quantityAfter(inv.getQuantity())
                            .reservedAfter(nextReserved)
                            .referenceType("ORDER")
                            .referenceId(order.getId())
                            .performedByUserId(actorUserId)
                            .note(reasonNote.length() > 250 ? reasonNote.substring(0, 250) : reasonNote)
                            .build());
                }
            }
        }
    }

    private void incrementCustomerCancelledCount(Long userId) {
        if (userId == null) return;
        userRepository.findById(userId).ifPresent(u -> {
            u.setCancelledOrdersCount(u.getCancelledOrdersCount() + 1);
            userRepository.save(u);
        });
    }

    private void assertAllSerialItemsFullyScanned(List<OrderItem> items, List<OrderItemSerial> assignedSerials) {
        Map<Long, Long> activeCountByItemId = assignedSerials.stream()
                .filter(ois -> ACTIVE_SERIAL_STATUSES.contains(ois.getSerialStatus()))
                .collect(Collectors.groupingBy(OrderItemSerial::getOrderItemId, Collectors.counting()));

        for (OrderItem item : items) {
            if (Boolean.TRUE.equals(item.getRequiresSerial())) {
                long scannedActive = activeCountByItemId.getOrDefault(item.getId(), 0L);
                if (scannedActive != item.getQuantity()) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "INCOMPLETE_SERIAL_SCAN",
                            "Sản phẩm '" + item.getProductNameSnapshot()
                                    + " (" + item.getSkuNameSnapshot() + ")' yêu cầu quét đủ " + item.getQuantity()
                                    + " mã IMEI trước khi xuất giao (hiện đã quét " + scannedActive + "/" + item.getQuantity() + " mã).");
                }
            }
        }
    }

    private void validateAllowedTransition(String current, String target, String channel) {
        boolean valid = switch (current) {
            case "PENDING", "CONFIRMED" -> Set.of("PREPARING", "CANCELLED").contains(target);
            case "PREPARING" -> {
                if ("CLICK_AND_COLLECT".equals(channel)) {
                    yield Set.of("READY_FOR_PICKUP", "CANCELLED").contains(target);
                }
                yield Set.of("SHIPPING", "READY_FOR_PICKUP", "CANCELLED").contains(target);
            }
            case "READY_FOR_PICKUP" -> Set.of("COMPLETED", "CANCELLED").contains(target);
            case "SHIPPING" -> Set.of("COMPLETED", "DELIVERY_FAILED").contains(target);
            default -> false;
        };

        if (!valid) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_STATE_TRANSITION",
                    "Không thể chuyển trạng thái đơn hàng trực tiếp từ bước hiện tại."
                            + ("DELIVERY_FAILED".equals(current) && "CANCELLED".equals(target)
                            ? " Vui lòng thực hiện bước 'Nhận hàng hoàn kho' để đối soát mã IMEI trước khi hủy đơn." : ""));
        }
    }

    private List<CheckoutLineDraft> resolveRequestedLineDrafts(User currentUser, List<RequestedSkuQty> explicitItems) {
        List<CheckoutLineDraft> drafts = new ArrayList<>();
        if (explicitItems != null && !explicitItems.isEmpty()) {
            for (RequestedSkuQty item : explicitItems) {
                if (item.getSkuId() != null && item.getQuantity() > 0) {
                    drafts.add(new CheckoutLineDraft(item.getSkuId(), item.getQuantity(), item.getCrossSellComboId()));
                }
            }
            return drafts;
        }

        Optional<Cart> cartOpt = cartRepository.findByUserId(currentUser.getId());
        if (cartOpt.isEmpty()) return drafts;
        List<CartItem> cartItems = cartItemRepository.findAllByCartIdWithSkuAndProduct(cartOpt.get().getId());
        for (CartItem ci : cartItems) {
            if (Boolean.TRUE.equals(ci.getIsSelected())) {
                drafts.add(new CheckoutLineDraft(ci.getSku().getId(), ci.getQuantity(), ci.getCrossSellComboId()));
            }
        }
        return drafts;
    }

    private Map<Long, Integer> mergeQtyBySku(List<CheckoutLineDraft> drafts) {
        Map<Long, Integer> map = new LinkedHashMap<>();
        for (CheckoutLineDraft d : drafts) {
            map.merge(d.skuId(), d.quantity(), Integer::sum);
        }
        return map;
    }

    private double[] resolveCoordinatesForEvaluation(User user, Long addressId, Double lat, Double lng) {
        if (addressId != null) {
            UserAddress addr = userAddressRepository.findByIdAndUserId(addressId, user.getId())
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy địa chỉ nhận hàng đã chọn."));
            if (addr.getLatitude() != null && addr.getLongitude() != null) {
                return new double[]{addr.getLatitude(), addr.getLongitude()};
            }
            GeocodingService.GeocodingResultDto geo = geocodingService.forwardGeocode(
                    String.format("%s, %s, %s, %s", addr.getStreetAddress(), addr.getWard(), addr.getDistrict(), addr.getProvince()));
            return new double[]{geo.getLatitude(), geo.getLongitude()};
        }
        if (lat != null && lng != null) {
            geocodingService.validateCoordinates(lat, lng);
            return new double[]{lat, lng};
        }
        return new double[]{10.774596, 106.703556};
    }

    private record ResolvedShippingDestination(
            String recipientName,
            String recipientPhone,
            String province,
            String district,
            String ward,
            String streetAddress,
            double latitude,
            double longitude
    ) {}

    private ResolvedShippingDestination resolveShippingDestination(User user, PlaceDeliveryOrderRequest req) {
        if (req.getAddressId() != null) {
            UserAddress addr = userAddressRepository.findByIdAndUserId(req.getAddressId(), user.getId())
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ADDRESS_NOT_FOUND",
                            "Không tìm thấy địa chỉ nhận hàng trong Sổ địa chỉ của bạn."));
            double lat = addr.getLatitude() != null ? addr.getLatitude() : 10.774596;
            double lng = addr.getLongitude() != null ? addr.getLongitude() : 106.703556;
            return new ResolvedShippingDestination(
                    addr.getRecipientName(),
                    addr.getRecipientPhone(),
                    addr.getProvince(),
                    addr.getDistrict(),
                    addr.getWard(),
                    addr.getStreetAddress(),
                    lat,
                    lng
            );
        }

        String rName = req.getRecipientName() != null ? req.getRecipientName().trim() : "";
        String rPhone = req.getRecipientPhone() != null ? req.getRecipientPhone().trim() : "";
        String prov = req.getProvince() != null && !req.getProvince().isBlank() ? req.getProvince().trim() : "TP. Hồ Chí Minh";
        String dist = req.getDistrict() != null && !req.getDistrict().isBlank() ? req.getDistrict().trim() : "Quận 1";
        String ward = req.getWard() != null && !req.getWard().isBlank() ? req.getWard().trim() : "Phường Bến Nghé";
        String street = req.getStreetAddress() != null ? req.getStreetAddress().trim() : "";

        if (rName.length() < 2) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RECIPIENT_NAME",
                    "Vui lòng chọn địa chỉ từ Sổ địa chỉ hoặc nhập Họ tên người nhận hợp lệ.");
        }
        if (!rPhone.matches("^0[0-9]{9}$")) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RECIPIENT_PHONE",
                    "Số điện thoại người nhận phải gồm đúng 10 chữ số bắt đầu bằng 0.");
        }
        if (street.length() < 3) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_SHIPPING_ADDRESS",
                    "Vui lòng nhập địa chỉ giao hàng chi tiết.");
        }

        double lat;
        double lng;
        if (req.getLatitude() != null && req.getLongitude() != null) {
            geocodingService.validateCoordinates(req.getLatitude(), req.getLongitude());
            lat = req.getLatitude();
            lng = req.getLongitude();
        } else {
            GeocodingService.GeocodingResultDto geo = geocodingService.forwardGeocode(
                    String.format("%s, %s, %s, %s", street, ward, dist, prov));
            lat = geo.getLatitude();
            lng = geo.getLongitude();
        }

        if (Boolean.TRUE.equals(req.getSaveToAddressBook())) {
            long existingCount = userAddressRepository.countByUserId(user.getId());
            userAddressRepository.save(UserAddress.builder()
                    .userId(user.getId())
                    .label("Địa chỉ đặt hàng")
                    .recipientName(rName)
                    .recipientPhone(rPhone)
                    .province(prov)
                    .district(dist)
                    .ward(ward)
                    .streetAddress(street)
                    .latitude(lat)
                    .longitude(lng)
                    .isDefault(existingCount == 0)
                    .build());
        }

        return new ResolvedShippingDestination(rName, rPhone, prov, dist, ward, street, lat, lng);
    }

    private String normalizeOnlinePaymentMethod(String raw) {
        if (raw == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "PAYMENT_METHOD_REQUIRED", "Vui lòng chọn phương thức thanh toán.");
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if ("CASH_ON_DELIVERY".equals(upper) || "COD".equals(upper)) {
            return "COD";
        }
        if ("VIETQR".equals(upper)) {
            return "VIETQR";
        }
        throw new AppException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_PAYMENT_METHOD",
                "Phương thức thanh toán không được hỗ trợ. Hệ thống chỉ chấp nhận Chuyển khoản SePay VietQR (VIETQR) hoặc Thanh toán tiền mặt khi nhận hàng (COD).");
    }

    @Transactional
    public OrderDetailDto cancelUnpaidPosOrderByStaff(User actor, Order lockedPosOrder, String reason) {
        String cleanReason = (reason != null && !reason.isBlank())
                ? reason.trim()
                : "Hủy phiên chờ khách quét mã VietQR tại quầy POS";
        cancelSingleFulfillmentOrderInternal(lockedPosOrder, actor.getId(), actor.getRole().name(), cleanReason);
        paymentTransactionRepository.findTopByOrderIdOrderByCreatedAtDescIdDesc(lockedPosOrder.getId())
                .ifPresent(tx -> {
                    if ("PENDING".equals(tx.getStatus())) {
                        tx.setStatus("EXPIRED");
                        paymentTransactionRepository.save(tx);
                    }
                });
        return getOrderDetailInternal(lockedPosOrder);
    }

    public static boolean isClickAndCollectPayAtStore(Order order) {
        return order != null
                && "CLICK_AND_COLLECT".equals(order.getOrderChannel())
                && "COD".equals(order.getPaymentMethod());
    }

    public static boolean isOrderExpiredForPayment(Order order, Instant now) {
        if (order == null) {
            return true;
        }
        if (Set.of("CANCELLED", "COMPLETED", "RETURNED_RMA").contains(order.getOrderStatus())) {
            return true;
        }
        if (isClickAndCollectPayAtStore(order)) {
            return order.getPickupHoldExpiresAt() != null && now.isAfter(order.getPickupHoldExpiresAt());
        }
        if ("VIETQR".equals(order.getPaymentMethod())) {
            return order.getPaymentExpiresAt() != null && now.isAfter(order.getPaymentExpiresAt());
        }
        return false;
    }

    public static boolean canOpenVietQrForOrder(Order order, Instant now) {
        if (order == null) {
            return false;
        }
        boolean supportsQr = "VIETQR".equals(order.getPaymentMethod()) || isClickAndCollectPayAtStore(order);
        boolean unpaid = Set.of("UNPAID", "PENDING").contains(order.getPaymentStatus());
        return supportsQr && unpaid && !isOrderExpiredForPayment(order, now);
    }

    public String getVietqrBankId() {
        return vietqrBankId;
    }

    public String getVietqrAccountNo() {
        return vietqrAccountNo;
    }

    public String buildVietQrImageUrl(BigDecimal amount, String orderCode) {
        long vndAmount = amount.setScale(0, RoundingMode.HALF_UP).longValue();
        String encodedInfo = URLEncoder.encode(orderCode, StandardCharsets.UTF_8);
        if ("SEPAY".equalsIgnoreCase(vietqrQrProvider != null ? vietqrQrProvider.trim() : "SEPAY")) {
            return String.format(
                    "https://qr.sepay.vn/img?acc=%s&bank=%s&amount=%d&des=%s",
                    URLEncoder.encode(vietqrAccountNo.trim(), StandardCharsets.UTF_8),
                    URLEncoder.encode(vietqrBankId.trim(), StandardCharsets.UTF_8),
                    vndAmount,
                    encodedInfo
            );
        }
        String encodedAccName = URLEncoder.encode(vietqrAccountName, StandardCharsets.UTF_8);
        return String.format(
                "https://img.vietqr.io/image/%s-%s-compact2.png?amount=%d&addInfo=%s&accountName=%s",
                vietqrBankId.trim(),
                vietqrAccountNo.trim(),
                vndAmount,
                encodedInfo,
                encodedAccName
        );
    }

    public String generateUniqueOrderCode(String prefix) {
        String datePart = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).format(CODE_DATE_FMT);
        String randomSuffix = String.format("%06d", (int) (Math.random() * 1_000_000));
        return prefix + "-" + datePart + "-" + randomSuffix;
    }

    private Order resolveOrderByIdOrCode(String idOrCode) {
        String trimmed = idOrCode != null ? idOrCode.trim() : "";
        if (trimmed.chars().allMatch(Character::isDigit) && !trimmed.isEmpty()) {
            return orderRepository.findByIdWithStore(Long.parseLong(trimmed))
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + trimmed));
        }
        return orderRepository.findByOrderCodeWithStore(trimmed)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng: " + trimmed));
    }

    public OrderDetailDto getOrderDetailInternal(Order order) {
        List<OrderItem> items = orderItemRepository.findByOrderIdWithSku(order.getId());
        List<OrderItemSerial> serials = orderItemSerialRepository.findByOrderIdWithSerial(order.getId());
        List<OrderStatusHistory> histories = orderStatusHistoryRepository.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId());
        PaymentTransaction latestTx = paymentTransactionRepository
                .findTopByOrderIdOrderByCreatedAtDescIdDesc(order.getId())
                .orElse(null);

        List<OrderDetailDto> subDtos = List.of();
        if (Boolean.TRUE.equals(order.getIsSplitParent())) {
            List<Order> subs = orderRepository.findByParentOrderIdWithStore(order.getId());
            subDtos = subs.stream().map(this::getOrderDetailInternal).toList();
        }

        String parentCode = null;
        if (order.getParentOrderId() != null) {
            parentCode = orderRepository.findById(order.getParentOrderId()).map(Order::getOrderCode).orElse(null);
        }

        String confirmedByName = order.getPaymentConfirmedByUserId() != null
                ? userRepository.findById(order.getPaymentConfirmedByUserId()).map(User::getFullName).orElse(null)
                : null;

        ShipmentSummaryDto shipmentDto = shipmentRepository.findByOrderId(order.getId())
                .map(sh -> ShipmentSummaryDto.builder()
                        .id(sh.getId())
                        .carrierCode(sh.getCarrierCode())
                        .trackingCode(sh.getTrackingCode())
                        .shippingLabelUrl(sh.getShippingLabelUrl())
                        .totalWeightGrams(sh.getTotalWeightGrams())
                        .codCollectAmount(sh.getCodCollectAmount())
                        .carrierShippingFee(sh.getCarrierShippingFee())
                        .shipmentStatus(sh.getShipmentStatus())
                        .pushedAt(sh.getPushedAt())
                        .deliveredAt(sh.getDeliveredAt())
                        .trackingLogs(shipmentTrackingLogRepository.findByShipmentIdOrderByEventTimeDescIdDesc(sh.getId()))
                        .build())
                .orElse(null);

        VatInvoiceService.VatInvoiceDto vatDto = vatInvoiceRepository.findByOrderId(order.getId())
                .map(v -> VatInvoiceService.VatInvoiceDto.builder()
                        .id(v.getId())
                        .orderId(v.getOrderId())
                        .orderCode(order.getOrderCode())
                        .buyerTaxCode(v.getBuyerTaxCode())
                        .buyerCompanyName(v.getBuyerCompanyName())
                        .buyerAddress(v.getBuyerAddress())
                        .receiverEmail(v.getReceiverEmail())
                        .provider(v.getProvider())
                        .invoiceTemplateCode(v.getInvoiceTemplateCode())
                        .invoiceSeries(v.getInvoiceSeries())
                        .invoiceNumber(v.getInvoiceNumber())
                        .taxAuthorityCode(v.getTaxAuthorityCode())
                        .amountBeforeVat(v.getAmountBeforeVat())
                        .totalVatAmount(v.getTotalVatAmount())
                        .totalAmountWithVat(v.getTotalAmountWithVat())
                        .vatBreakdown(v.getVatBreakdown())
                        .pdfDownloadUrl(v.getPdfDownloadUrl())
                        .xmlDownloadUrl(v.getXmlDownloadUrl())
                        .status(v.getStatus())
                        .issuedAt(v.getIssuedAt())
                        .emailSentAt(v.getEmailSentAt())
                        .errorMessage(v.getErrorMessage())
                        .createdAt(v.getCreatedAt())
                        .build())
                .orElse(null);

        return mapOrderToDto(order, parentCode, confirmedByName, items, serials, latestTx, shipmentDto, vatDto, histories, subDtos);
    }

    private List<OrderDetailDto> filterAndMapOrders(
            List<Order> orders,
            String channelFilter,
            String statusFilter,
            String paymentStatusFilter,
            String keyword,
            boolean includeSplitChildren
    ) {
        String ch = channelFilter != null ? channelFilter.trim().toUpperCase(Locale.ROOT) : "";
        String st = statusFilter != null ? statusFilter.trim().toUpperCase(Locale.ROOT) : "";
        String pm = paymentStatusFilter != null ? paymentStatusFilter.trim().toUpperCase(Locale.ROOT) : "";
        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";

        List<Order> preFiltered = orders.stream()
                .filter(o -> {
                    if (!ch.isEmpty() && !"ALL".equals(ch) && !ch.equals(o.getOrderChannel())) return false;
                    if (!st.isEmpty() && !"ALL".equals(st) && !st.equals(o.getOrderStatus())) return false;
                    if (!pm.isEmpty() && !"ALL".equals(pm) && !pm.equals(o.getPaymentStatus())) return false;
                    return true;
                })
                .toList();

        if (preFiltered.isEmpty()) return List.of();

        List<Long> parentIds = preFiltered.stream()
                .filter(o -> Boolean.TRUE.equals(o.getIsSplitParent()))
                .map(Order::getId)
                .toList();

        Map<Long, List<Order>> subsByParent = includeSplitChildren && !parentIds.isEmpty()
                ? orderRepository.findByParentOrderIdInWithStore(parentIds).stream()
                        .collect(Collectors.groupingBy(Order::getParentOrderId))
                : Map.of();

        Set<Long> allOrderIds = new LinkedHashSet<>(preFiltered.stream().map(Order::getId).toList());
        subsByParent.values().forEach(list -> list.forEach(s -> allOrderIds.add(s.getId())));

        Map<Long, List<OrderItem>> itemsByOrder = orderItemRepository.findByOrderIdInWithSku(allOrderIds)
                .stream()
                .collect(Collectors.groupingBy(OrderItem::getOrderId));
        Map<Long, List<OrderItemSerial>> serialsByOrder = orderItemSerialRepository.findByOrderIdInWithSerial(allOrderIds)
                .stream()
                .collect(Collectors.groupingBy(OrderItemSerial::getOrderId));
        Map<Long, PaymentTransaction> latestTxByOrder = new HashMap<>();
        for (PaymentTransaction tx : paymentTransactionRepository.findByOrderIdInOrderByCreatedAtDescIdDesc(allOrderIds)) {
            latestTxByOrder.putIfAbsent(tx.getOrderId(), tx);
        }
        Map<Long, Shipment> shipmentByOrder = shipmentRepository.findByOrderIdIn(allOrderIds).stream()
                .collect(Collectors.toMap(Shipment::getOrderId, s -> s, (a, b) -> a));
        Map<Long, VatInvoice> vatByOrder = vatInvoiceRepository.findByOrderIdIn(allOrderIds).stream()
                .collect(Collectors.toMap(VatInvoice::getOrderId, v -> v, (a, b) -> a));

        Set<Long> referencedParentIds = preFiltered.stream()
                .map(Order::getParentOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> parentCodeMap = referencedParentIds.isEmpty()
                ? Map.of()
                : orderRepository.findAllById(referencedParentIds).stream()
                        .collect(Collectors.toMap(Order::getId, Order::getOrderCode));

        Set<Long> confirmerUserIds = new LinkedHashSet<>();
        for (Order o : preFiltered) {
            if (o.getPaymentConfirmedByUserId() != null) {
                confirmerUserIds.add(o.getPaymentConfirmedByUserId());
            }
        }
        subsByParent.values().forEach(list -> list.forEach(s -> {
            if (s.getPaymentConfirmedByUserId() != null) {
                confirmerUserIds.add(s.getPaymentConfirmedByUserId());
            }
        }));
        Map<Long, String> confirmerNameMap = confirmerUserIds.isEmpty()
                ? Map.of()
                : userRepository.findAllById(confirmerUserIds).stream()
                        .collect(Collectors.toMap(User::getId, User::getFullName));

        return preFiltered.stream()
                .filter(o -> {
                    if (kw.isEmpty()) return true;
                    boolean mCode = o.getOrderCode().toLowerCase(Locale.ROOT).contains(kw);
                    boolean mCust = o.getCustomerName().toLowerCase(Locale.ROOT).contains(kw)
                            || o.getCustomerPhone().contains(kw);
                    List<OrderItem> ownAndSubItems = new ArrayList<>(itemsByOrder.getOrDefault(o.getId(), List.of()));
                    for (Order sub : subsByParent.getOrDefault(o.getId(), List.of())) {
                        ownAndSubItems.addAll(itemsByOrder.getOrDefault(sub.getId(), List.of()));
                    }
                    boolean mItem = ownAndSubItems.stream()
                            .anyMatch(i -> i.getProductNameSnapshot().toLowerCase(Locale.ROOT).contains(kw)
                                    || (i.getSkuCodeSnapshot() != null && i.getSkuCodeSnapshot().toLowerCase(Locale.ROOT).contains(kw))
                                    || i.getSku().getSkuCode().toLowerCase(Locale.ROOT).contains(kw));
                    boolean mImei = serialsByOrder.getOrDefault(o.getId(), List.of()).stream()
                            .anyMatch(s -> s.getSerial().getSerialNumber().contains(kw));
                    return mCode || mCust || mItem || mImei;
                })
                .map(o -> {
                    List<OrderDetailDto> subDtos = subsByParent.getOrDefault(o.getId(), List.of()).stream()
                            .map(sub -> mapOrderToDto(
                                    sub,
                                    o.getOrderCode(),
                                    sub.getPaymentConfirmedByUserId() != null ? confirmerNameMap.get(sub.getPaymentConfirmedByUserId()) : null,
                                    itemsByOrder.getOrDefault(sub.getId(), List.of()),
                                    serialsByOrder.getOrDefault(sub.getId(), List.of()),
                                    latestTxByOrder.get(sub.getId()),
                                    toLightShipmentDto(shipmentByOrder.get(sub.getId())),
                                    toLightVatDto(vatByOrder.get(sub.getId()), sub.getOrderCode()),
                                    List.of(),
                                    List.of()
                            ))
                            .toList();
                    return mapOrderToDto(
                            o,
                            o.getParentOrderId() != null ? parentCodeMap.get(o.getParentOrderId()) : null,
                            o.getPaymentConfirmedByUserId() != null ? confirmerNameMap.get(o.getPaymentConfirmedByUserId()) : null,
                            itemsByOrder.getOrDefault(o.getId(), List.of()),
                            serialsByOrder.getOrDefault(o.getId(), List.of()),
                            latestTxByOrder.get(o.getId()),
                            toLightShipmentDto(shipmentByOrder.get(o.getId())),
                            toLightVatDto(vatByOrder.get(o.getId()), o.getOrderCode()),
                            List.of(),
                            subDtos
                    );
                })
                .toList();
    }

    private ShipmentSummaryDto toLightShipmentDto(Shipment sh) {
        if (sh == null) return null;
        return ShipmentSummaryDto.builder()
                .id(sh.getId())
                .carrierCode(sh.getCarrierCode())
                .trackingCode(sh.getTrackingCode())
                .shippingLabelUrl(sh.getShippingLabelUrl())
                .totalWeightGrams(sh.getTotalWeightGrams())
                .codCollectAmount(sh.getCodCollectAmount())
                .carrierShippingFee(sh.getCarrierShippingFee())
                .shipmentStatus(sh.getShipmentStatus())
                .pushedAt(sh.getPushedAt())
                .deliveredAt(sh.getDeliveredAt())
                .trackingLogs(List.of())
                .build();
    }

    private VatInvoiceService.VatInvoiceDto toLightVatDto(VatInvoice v, String orderCode) {
        if (v == null) return null;
        return VatInvoiceService.VatInvoiceDto.builder()
                .id(v.getId())
                .orderId(v.getOrderId())
                .orderCode(orderCode)
                .buyerTaxCode(v.getBuyerTaxCode())
                .buyerCompanyName(v.getBuyerCompanyName())
                .invoiceNumber(v.getInvoiceNumber())
                .taxAuthorityCode(v.getTaxAuthorityCode())
                .totalAmountWithVat(v.getTotalAmountWithVat())
                .pdfDownloadUrl(v.getPdfDownloadUrl())
                .xmlDownloadUrl(v.getXmlDownloadUrl())
                .status(v.getStatus())
                .issuedAt(v.getIssuedAt())
                .build();
    }

    public OrderDetailDto mapOrderToDto(
            Order o,
            String parentOrderCode,
            String paymentConfirmedByName,
            List<OrderItem> items,
            List<OrderItemSerial> serials,
            PaymentTransaction tx,
            ShipmentSummaryDto shipmentDto,
            VatInvoiceService.VatInvoiceDto vatDto,
            List<OrderStatusHistory> histories,
            List<OrderDetailDto> subOrders
    ) {
        Map<Long, List<OrderItemSerial>> serialsByItem = serials.stream()
                .collect(Collectors.groupingBy(OrderItemSerial::getOrderItemId));

        List<OrderItemDto> itemDtos = items.stream().map(item -> {
            List<OrderItemSerial> itemSerials = serialsByItem.getOrDefault(item.getId(), List.of());
            List<AssignedSerialDto> serialDetails = itemSerials.stream().map(ois -> {
                ProductSerial ps = ois.getSerial();
                String replacedImei = null;
                if (ois.getReplacedBySerialId() != null) {
                    replacedImei = productSerialRepository.findById(ois.getReplacedBySerialId())
                            .map(ProductSerial::getSerialNumber)
                            .orElse(null);
                }
                return AssignedSerialDto.builder()
                        .id(ois.getId())
                        .serialId(ps.getId())
                        .serialNumber(ps.getSerialNumber())
                        .serialStatus(ois.getSerialStatus())
                        .warrantyActivatedAt(ps.getWarrantyActivatedAt())
                        .warrantyExpiresAt(ps.getWarrantyExpiresAt())
                        .replacedByImei(replacedImei)
                        .scannedAt(ois.getScannedAt())
                        .build();
            }).toList();

            List<String> activeImeis = itemSerials.stream()
                    .filter(ois -> ACTIVE_SERIAL_STATUSES.contains(ois.getSerialStatus()))
                    .map(ois -> ois.getSerial().getSerialNumber())
                    .toList();

            ProductSku sku = item.getSku();
            Product prod = sku.getProduct();
            String resolvedSkuCode = (item.getSkuCodeSnapshot() != null && !item.getSkuCodeSnapshot().isBlank())
                    ? item.getSkuCodeSnapshot()
                    : sku.getSkuCode();
            String resolvedThumbnail = (item.getThumbnailUrlSnapshot() != null && !item.getThumbnailUrlSnapshot().isBlank())
                    ? item.getThumbnailUrlSnapshot()
                    : (sku.getThumbnailUrl() != null ? sku.getThumbnailUrl() : prod.getThumbnailUrl());
            Map<String, Object> resolvedVariantAttrs = (item.getVariantAttributesSnapshot() != null && !item.getVariantAttributesSnapshot().isEmpty())
                    ? item.getVariantAttributesSnapshot()
                    : (sku.getVariantAttributes() != null ? sku.getVariantAttributes() : Map.of());
            return OrderItemDto.builder()
                    .id(item.getId())
                    .skuId(sku.getId())
                    .productId(prod.getId())
                    .skuCode(resolvedSkuCode)
                    .productSlug(prod.getSlug())
                    .thumbnailUrl(resolvedThumbnail)
                    .productNameSnapshot(item.getProductNameSnapshot())
                    .skuNameSnapshot(item.getSkuNameSnapshot())
                    .variantAttributesSnapshot(resolvedVariantAttrs)
                    .requiresSerial(item.getRequiresSerial())
                    .quantity(item.getQuantity())
                    .listPrice(item.getListPrice())
                    .unitPrice(item.getUnitPrice())
                    .discountAmount(item.getDiscountAmount())
                    .vatRate(item.getVatRate())
                    .vatAmount(item.getVatAmount())
                    .totalAmount(item.getLineTotalAmount())
                    .flashSaleItemId(item.getFlashSaleItemId())
                    .crossSellComboId(item.getCrossSellComboId())
                    .activeSerialCount(activeImeis.size())
                    .assignedImeis(activeImeis)
                    .serialDetails(serialDetails)
                    .build();
        }).toList();

        Instant now = Instant.now();
        boolean isMethod4 = isClickAndCollectPayAtStore(o);
        boolean qrEligible = canOpenVietQrForOrder(o, now);

        PaymentInfoDto paymentInfo = null;
        if (tx != null || "VIETQR".equals(o.getPaymentMethod()) || isMethod4) {
            String qrUrl = null;
            String resolvedBankId = ("VIETQR".equals(o.getPaymentMethod()) || isMethod4) ? vietqrBankId : null;
            String resolvedBankAcc = vietqrAccountNo;
            String resolvedBankAccName = ("VIETQR".equals(o.getPaymentMethod()) || isMethod4) ? vietqrAccountName : null;
            String resolvedTransferContent = o.getOrderCode();

            if ("VIETQR".equals(o.getPaymentMethod())) {
                qrUrl = (tx != null && tx.getVietqrString() != null)
                        ? tx.getVietqrString()
                        : buildVietQrImageUrl(o.getTotalAmount(), o.getOrderCode());
                if (tx != null && tx.getBankAccountNo() != null) resolvedBankAcc = tx.getBankAccountNo();
                if (tx != null && tx.getTransferContent() != null) resolvedTransferContent = tx.getTransferContent();
            } else if (isMethod4) {
                qrUrl = qrEligible ? buildVietQrImageUrl(o.getTotalAmount(), o.getOrderCode()) : null;
            } else {
                resolvedBankAcc = tx != null ? tx.getBankAccountNo() : null;
                resolvedTransferContent = tx != null ? tx.getTransferContent() : null;
            }
            paymentInfo = PaymentInfoDto.builder()
                    .transactionCode(tx != null ? tx.getTransactionCode() : ("TX-" + o.getOrderCode()))
                    .paymentProvider(tx != null ? tx.getPaymentProvider() : o.getPaymentMethod())
                    .status(tx != null ? tx.getStatus() : o.getPaymentStatus())
                    .amount("PAID".equals(o.getPaymentStatus()) && tx != null ? tx.getAmount() : o.getTotalAmount())
                    .bankId(resolvedBankId)
                    .bankAccountNo(resolvedBankAcc)
                    .bankAccountName(resolvedBankAccName)
                    .transferContent(resolvedTransferContent)
                    .vietqrImageUrl(qrUrl)
                    .expiresAt(isMethod4 ? null : (tx != null && tx.getExpiresAt() != null ? tx.getExpiresAt() : o.getPaymentExpiresAt()))
                    .gatewayTransactionId(tx != null ? tx.getGatewayTransactionId() : null)
                    .paidAt(tx != null && tx.getPaidAt() != null ? tx.getPaidAt() : o.getPaidAt())
                    .build();
        }

        List<OrderHistoryDto> historyDtos = histories.stream()
                .map(h -> OrderHistoryDto.builder()
                        .id(h.getId())
                        .fromStatus(h.getFromStatus())
                        .toStatus(h.getToStatus())
                        .changedByUserId(h.getChangedByUserId())
                        .changeSource(h.getChangeSource())
                        .note(h.getNote())
                        .createdAt(h.getCreatedAt())
                        .build())
                .toList();

        Store st = o.getStore();
        String fullShippingAddr = buildFullShippingAddress(o);

        boolean canCancel = Boolean.TRUE.equals(o.getIsSplitParent())
                ? (!subOrders.isEmpty() && subOrders.stream().allMatch(s -> Boolean.TRUE.equals(s.getCanCustomerCancel())))
                : CUSTOMER_CANCELLABLE_STATUSES.contains(o.getOrderStatus());

        return OrderDetailDto.builder()
                .id(o.getId())
                .orderCode(o.getOrderCode())
                .parentOrderId(o.getParentOrderId())
                .parentOrderCode(parentOrderCode)
                .isSplitParent(o.getIsSplitParent())
                .orderChannel(o.getOrderChannel())
                .storeId(st != null ? st.getId() : null)
                .storeCode(st != null ? st.getCode() : null)
                .storeName(st != null ? st.getName() : (Boolean.TRUE.equals(o.getIsSplitParent()) ? "Đơn tách đa chi nhánh" : ""))
                .storeAddress(st != null ? st.getAddress() : "")
                .storeHotline(st != null ? st.getHotline() : "")
                .storeLatitude(st != null ? st.getLatitude() : null)
                .storeLongitude(st != null ? st.getLongitude() : null)
                .userId(o.getUserId())
                .customerName(o.getCustomerName())
                .customerPhone(o.getCustomerPhone())
                .customerEmail(o.getCustomerEmail())
                .shippingProvince(o.getShippingProvince())
                .shippingDistrict(o.getShippingDistrict())
                .shippingWard(o.getShippingWard())
                .shippingStreetAddress(o.getShippingStreetAddress())
                .shippingAddress(fullShippingAddr)
                .shippingLatitude(o.getShippingLatitude())
                .shippingLongitude(o.getShippingLongitude())
                .distanceKm(o.getDistanceKm())
                .expectedPickupAt(o.getExpectedPickupAt())
                .pickupHoldExpiresAt(o.getPickupHoldExpiresAt())
                .pickupCode(o.getPickupCode())
                .paymentMethod(o.getPaymentMethod())
                .actualPaymentMethod(o.getActualPaymentMethod())
                .paymentConfirmedByUserId(o.getPaymentConfirmedByUserId())
                .paymentConfirmedByName(paymentConfirmedByName)
                .vietqrEligible(qrEligible)
                .paymentStatus(o.getPaymentStatus())
                .paymentExpiresAt(o.getPaymentExpiresAt())
                .paidAt(o.getPaidAt())
                .orderStatus(o.getOrderStatus())
                .canCustomerCancel(canCancel)
                .subtotalAmount(o.getSubtotalAmount())
                .shippingFee(o.getShippingFee())
                .voucherId(o.getVoucherId())
                .voucherDiscountAmount(o.getVoucherDiscountAmount())
                .comboDiscountAmount(o.getComboDiscountAmount())
                .loyaltyPointsRedeemed(o.getLoyaltyPointsRedeemed())
                .loyaltyDiscountAmount(o.getLoyaltyDiscountAmount())
                .loyaltyPointsEarned(o.getLoyaltyPointsEarned())
                .totalVatAmount(o.getTotalVatAmount())
                .totalAmount(o.getTotalAmount())
                .refundedAmount(o.getRefundedAmount())
                .requiresVatInvoice(o.getRequiresVatInvoice())
                .vatInvoice(vatDto)
                .shipment(shipmentDto)
                .note(o.getNote())
                .cancelReason(o.getCancelReason())
                .cancelledAt(o.getCancelledAt())
                .completedAt(o.getCompletedAt())
                .createdAt(o.getCreatedAt())
                .items(itemDtos)
                .paymentInfo(paymentInfo)
                .histories(historyDtos)
                .subOrders(subOrders)
                .build();
    }

    private String buildFullShippingAddress(Order o) {
        List<String> parts = new ArrayList<>();
        if (o.getShippingStreetAddress() != null && !o.getShippingStreetAddress().isBlank()) parts.add(o.getShippingStreetAddress());
        if (o.getShippingWard() != null && !o.getShippingWard().isBlank()) parts.add(o.getShippingWard());
        if (o.getShippingDistrict() != null && !o.getShippingDistrict().isBlank()) parts.add(o.getShippingDistrict());
        if (o.getShippingProvince() != null && !o.getShippingProvince().isBlank()) parts.add(o.getShippingProvince());
        if (!parts.isEmpty()) {
            return String.join(", ", parts);
        }
        return o.getStore() != null ? o.getStore().getAddress() : "";
    }
}
