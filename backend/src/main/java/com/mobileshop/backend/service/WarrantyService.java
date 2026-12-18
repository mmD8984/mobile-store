package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.util.ImeiValidator;
import lombok.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * CN 12: Tra cứu Bảo hành Điện tử theo Mã IMEI / Serial 15 số hoặc theo SĐT + Mã đơn hàng.
 * Hỗ trợ đầy đủ trường hợp 1 dòng OrderItem mua N máy (1-N IMEI) và lịch sử thu hồi đổi trả RETURNED_DEFECTIVE.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WarrantyService {

    private final ProductSerialRepository productSerialRepository;
    private final OrderItemSerialRepository orderItemSerialRepository;
    private final OrderRepository orderRepository;
    private final StoreRepository storeRepository;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WarrantyRecordDto {
        private String imei;
        private String orderCode;
        private String productName;
        private String skuCode;
        private String variantName;
        private Map<String, Object> variantAttributes;
        private String thumbnailUrl;
        private String soldStoreName;
        private String soldStoreAddress;
        private String customerNameMasked;
        private Instant soldAt;
        private Instant warrantyActivatedAt;
        private Instant warrantyExpiresAt;
        private Short warrantyMonths;
        private String serialLifecycleStatus;
        private String effectiveWarrantyStatus; // ACTIVE | EXPIRED | RETURNED_DEFECTIVE
        private String statusLabel;
        private Long remainingDays;
        private String replacedByImei;
    }

    public List<WarrantyRecordDto> lookupByImei(String rawImei) {
        String cleanImei = rawImei != null ? rawImei.trim() : "";
        if (!ImeiValidator.is15Digits(cleanImei)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMEI_FORMAT",
                    "Mã IMEI tra cứu phải gồm đúng 15 chữ số.");
        }

        Optional<ProductSerial> psOpt = productSerialRepository.findBySerialNumberWithSkuAndProduct(cleanImei);
        if (psOpt.isEmpty()) {
            throw new AppException(HttpStatus.NOT_FOUND, "WARRANTY_IMEI_NOT_FOUND",
                    "Không tìm thấy thông tin bảo hành cho mã IMEI: " + cleanImei);
        }

        ProductSerial ps = psOpt.get();
        if (!"SOLD".equals(ps.getStatus()) && !"RETURNED_DEFECTIVE".equals(ps.getStatus())) {
            throw new AppException(HttpStatus.NOT_FOUND, "WARRANTY_NOT_ACTIVATED",
                    "Thiết bị có mã IMEI " + cleanImei + " chưa được kích hoạt bảo hành điện tử.");
        }

        String orderCode = orderItemSerialRepository.findBySerialNumberOrderByScannedAtDesc(cleanImei)
                .stream()
                .findFirst()
                .flatMap(ois -> orderRepository.findById(ois.getOrderId()))
                .map(Order::getOrderCode)
                .orElse(null);

        return List.of(toWarrantyDto(ps, orderCode));
    }

    public List<WarrantyRecordDto> lookupByPhoneAndOrderCode(String rawPhone, String rawOrderCode) {
        String phone = rawPhone != null ? rawPhone.trim() : "";
        String code = rawOrderCode != null ? rawOrderCode.trim() : "";

        if (!phone.matches("^0[0-9]{9}$")) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_PHONE",
                    "Số điện thoại tra cứu phải gồm 10 chữ số hợp lệ.");
        }
        if (code.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "ORDER_CODE_REQUIRED",
                    "Vui lòng nhập Mã đơn hàng cần tra cứu bảo hành.");
        }

        Order order = orderRepository.findByOrderCodeWithStore(code)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND",
                        "Không tìm thấy đơn hàng với mã: " + code));

        if (!phone.equals(order.getCustomerPhone())) {
            throw new AppException(HttpStatus.NOT_FOUND, "ORDER_PHONE_MISMATCH",
                    "Số điện thoại không khớp với thông tin mua hàng của đơn " + code + ".");
        }

        if (!"COMPLETED".equals(order.getOrderStatus()) && !"RETURNED_RMA".equals(order.getOrderStatus())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "ORDER_NOT_COMPLETED",
                    "Đơn hàng " + code + " đang ở trạng thái " + order.getOrderStatus()
                            + ", chưa hoàn tất giao nhận nên chưa kích hoạt bảo hành điện tử.");
        }

        List<OrderItemSerial> serialLinks = orderItemSerialRepository.findByOrderIdWithSerial(order.getId());
        if (serialLinks.isEmpty()) {
            throw new AppException(HttpStatus.NOT_FOUND, "NO_SERIAL_ITEMS_IN_ORDER",
                    "Đơn hàng " + code + " không chứa thiết bị quản lý bảo hành theo mã IMEI 15 số.");
        }

        Map<Long, Store> storesById = storeRepository.findAll().stream()
                .collect(Collectors.toMap(Store::getId, s -> s));

        List<WarrantyRecordDto> results = new ArrayList<>();
        for (OrderItemSerial ois : serialLinks) {
            ProductSerial ps = ois.getSerial();
            results.add(toWarrantyDtoWithStoreMap(ps, ois.getSerialStatus(), ois.getReplacedBySerialId(), order.getOrderCode(), storesById));
        }
        return results;
    }

    private WarrantyRecordDto toWarrantyDto(ProductSerial ps, String orderCode) {
        Map<Long, Store> storesById = storeRepository.findAll().stream()
                .collect(Collectors.toMap(Store::getId, s -> s));
        return toWarrantyDtoWithStoreMap(ps, ps.getStatus(), ps.getReplacedBySerialId(), orderCode, storesById);
    }

    private WarrantyRecordDto toWarrantyDtoWithStoreMap(
            ProductSerial ps,
            String serialStatus,
            Long overrideReplacedId,
            String orderCode,
            Map<Long, Store> storesById
    ) {
        ProductSku sku = ps.getSku();
        Product product = sku.getProduct();
        Store soldStore = ps.getSoldStoreId() != null ? storesById.get(ps.getSoldStoreId()) : null;

        Long repId = overrideReplacedId != null ? overrideReplacedId : ps.getReplacedBySerialId();
        String replacedByImei = null;
        if (repId != null) {
            replacedByImei = productSerialRepository.findById(repId)
                    .map(ProductSerial::getSerialNumber)
                    .orElse(null);
        }

        Instant now = Instant.now();
        Instant expiresAt = ps.getWarrantyExpiresAt();
        String effectiveStatus;
        String statusLabel;
        long remainingDays = 0;

        if ("RETURNED_DEFECTIVE".equals(serialStatus)
                || "RETURNED_DEFECTIVE".equals(ps.getStatus())
                || "VOIDED_BY_RMA".equals(ps.getWarrantyStatus())) {
            effectiveStatus = "RETURNED_DEFECTIVE";
            statusLabel = replacedByImei != null
                    ? "Đã thu hồi đổi trả (Thay thế bởi IMEI: " + replacedByImei + ")"
                    : "Đã thu hồi đổi trả (Hủy hiệu lực bảo hành)";
        } else if (expiresAt != null && expiresAt.isBefore(now)) {
            effectiveStatus = "EXPIRED";
            statusLabel = "Đã hết hạn bảo hành";
        } else {
            effectiveStatus = "ACTIVE";
            if (expiresAt != null) {
                remainingDays = Math.max(0, Duration.between(now, expiresAt).toDays());
            }
            statusLabel = "Còn hạn bảo hành (" + remainingDays + " ngày còn lại)";
        }

        return WarrantyRecordDto.builder()
                .imei(ps.getSerialNumber())
                .orderCode(orderCode)
                .productName(product.getName())
                .skuCode(sku.getSkuCode())
                .variantName(sku.getName())
                .variantAttributes(sku.getVariantAttributes() != null ? sku.getVariantAttributes() : Map.of())
                .thumbnailUrl(sku.getThumbnailUrl() != null ? sku.getThumbnailUrl() : product.getThumbnailUrl())
                .soldStoreName(soldStore != null ? soldStore.getName() : "Hệ thống MobileStore")
                .soldStoreAddress(soldStore != null ? soldStore.getAddress() : "")
                .customerNameMasked(maskCustomerName(ps.getCustomerName()))
                .soldAt(ps.getSoldAt())
                .warrantyActivatedAt(ps.getWarrantyActivatedAt())
                .warrantyExpiresAt(expiresAt)
                .warrantyMonths(ps.getWarrantyMonths())
                .serialLifecycleStatus(serialStatus)
                .effectiveWarrantyStatus(effectiveStatus)
                .statusLabel(statusLabel)
                .remainingDays(remainingDays)
                .replacedByImei(replacedByImei)
                .build();
    }

    private String maskCustomerName(String name) {
        if (name == null || name.isBlank()) return "Khách hàng MobileStore";
        String trimmed = name.trim();
        if (trimmed.length() <= 3) return trimmed.charAt(0) + "**";
        return trimmed.substring(0, Math.min(4, trimmed.length() - 2)) + "***" + trimmed.substring(trimmed.length() - 2);
    }
}
