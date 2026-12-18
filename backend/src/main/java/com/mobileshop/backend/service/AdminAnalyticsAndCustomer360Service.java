package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.security.StoreScopeGuard;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;

/**
 * CN 35 & CN 36:
 * - Hồ sơ Khách hàng 360 Độ (Customer 360): Tổng chi tiêu, hạng thẻ Loyalty, lịch sử đơn Online/Click&Collect/POS,
 *   toàn bộ thiết bị IMEI đã mua & bảo hành, ghi chú CSKH nội bộ, khóa/mở tài khoản (chặn tuyệt đối sửa SĐT/Email định danh).
 * - Dashboard KPI & Báo cáo Phân bổ Doanh thu Thuần Chuỗi O2O (loại trừ is_split_parent=true chống nhân đôi doanh thu,
 *   trừ refunded_amount) + Xuất báo cáo Excel (.xlsx).
 */
@Service
@RequiredArgsConstructor
public class AdminAnalyticsAndCustomer360Service {

    private final EntityManager entityManager;
    private final UserRepository userRepository;
    private final StoreRepository storeRepository;
    private final OrderRepository orderRepository;
    private final ProductSerialRepository productSerialRepository;
    private final LoyaltyPointTransactionRepository loyaltyTxRepository;
    private final StoreInventoryRepository storeInventoryRepository;
    private final OrderService orderService;
    private final StoreScopeGuard storeScopeGuard;

    // =========================================================================
    // DTOs - CUSTOMER 360 (CN 35)
    // =========================================================================

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Customer360SummaryItemDto {
        private Long userId;
        private String fullName;
        private String accountType;
        private String phoneNumber;
        private String email;
        private String status;
        private String loyaltyTierCode;
        private String loyaltyTierName;
        private Integer loyaltyPoints;
        private BigDecimal lifetimeSpend;
        private BigDecimal annualSpend;
        private Integer completedOrdersCount;
        private Integer cancelledOrdersCount;
        private BigDecimal cancelRatePercent;
        private Long ownedDevicesCount;
        private String customerTags;
        private String internalCareNotes;
        private Instant memberSince;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CustomerOwnedDeviceDto {
        private Long serialId;
        private String serialNumber;
        private String skuCode;
        private String productName;
        private String skuName;
        private String soldStoreName;
        private String lifecycleStatus;
        private String warrantyStatus;
        private Long remainingWarrantyDays;
        private String replacedByImei;
        private Instant soldAt;
        private Instant warrantyExpiresAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Customer360DetailDto {
        private Customer360SummaryItemDto profile;
        private List<OrderService.OrderDetailDto> orders;
        private List<CustomerOwnedDeviceDto> devices;
        private List<LoyaltyPointTransaction> loyaltyHistory;
    }

    @Data
    public static class UpdateCustomerCareNoteRequest {
        private String customerTags;
        private String internalCareNotes;
        // Bẫy kiểm tra an toàn: Nếu request cố tình truyền phoneNumber hoặc email khác giá trị gốc -> chặn ngay 400!
        private String phoneNumber;
        private String email;
    }

    @Data
    public static class UpdateCustomerStatusRequest {
        private String status;
        private String reason;
    }

    // =========================================================================
    // DTOs - DASHBOARD KPI & O2O REVENUE ATTRIBUTION (CN 36)
    // =========================================================================

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChannelRevenueDto {
        private String orderChannel;
        private String channelLabel;
        private long ordersCount;
        private BigDecimal realizedRevenue;
        private double revenueSharePercent;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyRevenuePointDto {
        private String reportDate;
        private long completedOrdersCount;
        private BigDecimal realizedRevenue;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BranchAttributionDto {
        private Long storeId;
        private String storeCode;
        private String storeName;
        private long completedOrdersCount;
        private BigDecimal deliveryRevenue;
        private BigDecimal clickCollectRevenue;
        private BigDecimal posRevenue;
        private BigDecimal grossRevenue;
        private BigDecimal refundedAmount;
        private BigDecimal realizedRevenue;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TopSellingSkuDto {
        private Long skuId;
        private String skuCode;
        private String productName;
        private String skuName;
        private long unitsSold;
        private BigDecimal revenue;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LowStockAlertItemDto {
        private Long storeId;
        private String storeName;
        private Long skuId;
        private String skuCode;
        private String productName;
        private String skuName;
        private Integer physicalQuantity;
        private Integer reservedQuantity;
        private Integer availableQuantity;
        private Integer lowStockThreshold;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DashboardKpiReportDto {
        private String fromDate;
        private String toDate;
        private BigDecimal realizedNetRevenue;
        private BigDecimal grossRevenue;
        private BigDecimal totalRefundedAmount;
        private BigDecimal averageOrderValue;
        private long totalOrdersCount;
        private long completedOrdersCount;
        private long processingOrdersCount;
        private long cancelledOrdersCount;
        private double completionRatePercent;
        private double cancelRatePercent;
        private List<ChannelRevenueDto> channelBreakdown;
        private List<DailyRevenuePointDto> dailySeries;
        private List<BranchAttributionDto> branchAttributions;
        private List<TopSellingSkuDto> topSellingSkus;
        private List<LowStockAlertItemDto> lowStockAlerts;
    }

    // =========================================================================
    // 1. CUSTOMER 360 IMPLEMENTATION (CN 35)
    // =========================================================================

    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<Customer360SummaryItemDto> listCustomers360(
            User admin,
            String keyword,
            String tierCode,
            String status
    ) {
        storeScopeGuard.requireAdmin(admin);
        StringBuilder sql = new StringBuilder("""
                SELECT
                    v.user_id,
                    v.full_name,
                    v.phone_number,
                    v.email,
                    u.status,
                    u.google_sub,
                    v.loyalty_tier_code,
                    v.loyalty_tier_name,
                    v.loyalty_points,
                    v.lifetime_spend,
                    v.annual_spend,
                    v.completed_orders_count,
                    v.cancelled_orders_count,
                    v.cancel_rate_percent,
                    v.owned_devices_count,
                    v.customer_tags,
                    v.internal_care_notes,
                    v.member_since
                FROM vw_customer_360_summary v
                JOIN users u ON u.id = v.user_id
                WHERE 1 = 1
                """);

        Map<String, Object> params = new HashMap<>();
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (unaccent(lower(v.full_name)) LIKE unaccent(lower(:kw)) OR lower(COALESCE(v.phone_number, '')) LIKE lower(:kw) OR lower(COALESCE(v.email, '')) LIKE lower(:kw)) ");
            params.put("kw", "%" + keyword.trim() + "%");
        }
        if (tierCode != null && !tierCode.isBlank() && !"ALL".equalsIgnoreCase(tierCode)) {
            sql.append(" AND UPPER(COALESCE(v.loyalty_tier_code, 'STANDARD')) = :tierCode ");
            params.put("tierCode", tierCode.trim().toUpperCase(Locale.ROOT));
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            sql.append(" AND UPPER(u.status) = :uStatus ");
            params.put("uStatus", status.trim().toUpperCase(Locale.ROOT));
        }
        sql.append(" ORDER BY v.lifetime_spend DESC, v.user_id DESC ");

        Query q = entityManager.createNativeQuery(sql.toString());
        params.forEach(q::setParameter);

        List<Object[]> rows = q.getResultList();
        return rows.stream().map(this::mapCustomerSummaryRow).toList();
    }

    @Transactional(readOnly = true)
    public Customer360DetailDto getCustomer360Detail(User admin, Long customerId) {
        storeScopeGuard.requireAdmin(admin);
        User customer = userRepository.findById(customerId)
                .filter(u -> u.getRole() == Role.CUSTOMER)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ khách hàng #" + customerId));

        List<Customer360SummaryItemDto> single = listCustomers360(admin, null, null, null).stream()
                .filter(c -> c.getUserId().equals(customerId))
                .toList();
        Customer360SummaryItemDto summary = !single.isEmpty()
                ? single.get(0)
                : Customer360SummaryItemDto.builder()
                        .userId(customer.getId())
                        .fullName(customer.getFullName())
                        .accountType(customer.getPhoneNumber() != null ? "PHONE" : "GOOGLE")
                        .phoneNumber(customer.getPhoneNumber())
                        .email(customer.getEmail())
                        .status(customer.getStatus().name())
                        .loyaltyPoints(customer.getLoyaltyPoints())
                        .lifetimeSpend(customer.getLifetimeSpend())
                        .annualSpend(customer.getAnnualSpend())
                        .completedOrdersCount(customer.getCompletedOrdersCount())
                        .cancelledOrdersCount(customer.getCancelledOrdersCount())
                        .memberSince(customer.getCreatedAt())
                        .build();

        List<Order> customerOrders = orderRepository.findByUserIdWithStore(customerId).stream()
                .filter(o -> !Boolean.TRUE.equals(o.getIsSplitParent()))
                .toList();
        List<OrderService.OrderDetailDto> orderDtos = customerOrders.stream()
                .map(orderService::getOrderDetailInternal)
                .toList();

        Map<Long, String> storeNames = new HashMap<>();
        for (Store s : storeRepository.findAll()) {
            storeNames.put(s.getId(), s.getName());
        }

        List<ProductSerial> serials = productSerialRepository.findBySoldToUserIdWithDetails(customerId);
        Instant now = Instant.now();
        List<CustomerOwnedDeviceDto> deviceDtos = serials.stream().map(ps -> {
            String repImei = ps.getReplacedBySerialId() != null
                    ? productSerialRepository.findById(ps.getReplacedBySerialId()).map(ProductSerial::getSerialNumber).orElse(null)
                    : null;
            long remDays = ps.getWarrantyExpiresAt() != null && ps.getWarrantyExpiresAt().isAfter(now)
                    ? Duration.between(now, ps.getWarrantyExpiresAt()).toDays()
                    : 0L;
            String effWarranty = "VOIDED_BY_RMA".equals(ps.getWarrantyStatus())
                    ? "VOIDED_BY_RMA"
                    : (ps.getWarrantyExpiresAt() != null && ps.getWarrantyExpiresAt().isBefore(now) ? "EXPIRED" : ps.getWarrantyStatus());
            return CustomerOwnedDeviceDto.builder()
                    .serialId(ps.getId())
                    .serialNumber(ps.getSerialNumber())
                    .skuCode(ps.getSku().getSkuCode())
                    .productName(ps.getSku().getProduct().getName())
                    .skuName(ps.getSku().getName())
                    .soldStoreName(ps.getSoldStoreId() != null ? storeNames.getOrDefault(ps.getSoldStoreId(), "—") : "—")
                    .lifecycleStatus(ps.getStatus())
                    .warrantyStatus(effWarranty)
                    .remainingWarrantyDays(remDays)
                    .replacedByImei(repImei)
                    .soldAt(ps.getSoldAt())
                    .warrantyExpiresAt(ps.getWarrantyExpiresAt())
                    .build();
        }).toList();

        return Customer360DetailDto.builder()
                .profile(summary)
                .orders(orderDtos)
                .devices(deviceDtos)
                .loyaltyHistory(loyaltyTxRepository.findByUserIdOrderByCreatedAtDescIdDesc(customerId))
                .build();
    }

    /**
     * CN 35 Bước 5-6: Cập nhật nhãn phân loại & ghi chú CSKH nội bộ.
     * Chặn tuyệt đối Admin tự ý chỉnh sửa Số điện thoại hoặc Email định danh của khách hàng!
     */
    @Transactional
    public Customer360DetailDto updateCustomerCareNotes(User admin, Long customerId, UpdateCustomerCareNoteRequest req) {
        storeScopeGuard.requireAdmin(admin);
        User customer = userRepository.findById(customerId)
                .filter(u -> u.getRole() == Role.CUSTOMER)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy khách hàng #" + customerId));

        if (req.getPhoneNumber() != null && !Objects.equals(req.getPhoneNumber().trim(), customer.getPhoneNumber())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "IMMUTABLE_CUSTOMER_IDENTITY",
                    "Không được phép chỉnh sửa Số điện thoại định danh gốc của khách hàng.");
        }
        if (req.getEmail() != null && !Objects.equals(req.getEmail().trim(), customer.getEmail())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "IMMUTABLE_CUSTOMER_IDENTITY",
                    "Không được phép chỉnh sửa địa chỉ Email định danh gốc của khách hàng.");
        }

        customer.setCustomerTags(req.getCustomerTags() != null ? req.getCustomerTags().trim() : null);
        customer.setInternalCareNotes(req.getInternalCareNotes() != null ? req.getInternalCareNotes().trim() : null);
        userRepository.save(customer);

        return getCustomer360Detail(admin, customerId);
    }

    @Transactional
    public Customer360DetailDto updateCustomerAccountStatus(User admin, Long customerId, UpdateCustomerStatusRequest req) {
        storeScopeGuard.requireAdmin(admin);
        User customer = userRepository.findById(customerId)
                .filter(u -> u.getRole() == Role.CUSTOMER)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy khách hàng #" + customerId));

        String target = req.getStatus() != null ? req.getStatus().trim().toUpperCase(Locale.ROOT) : "";
        if (!"ACTIVE".equals(target) && !"LOCKED".equals(target)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Trạng thái tài khoản chỉ chấp nhận ACTIVE hoặc LOCKED.");
        }

        customer.setStatus(UserStatus.valueOf(target));
        if ("LOCKED".equals(target)) {
            customer.setTokenVersion(customer.getTokenVersion() + 1);
        }
        if (req.getReason() != null && !req.getReason().isBlank()) {
            String notePrefix = "[" + target + "] " + req.getReason().trim();
            customer.setInternalCareNotes(customer.getInternalCareNotes() != null && !customer.getInternalCareNotes().isBlank()
                    ? customer.getInternalCareNotes() + "\n" + notePrefix
                    : notePrefix);
        }
        userRepository.save(customer);

        return getCustomer360Detail(admin, customerId);
    }

    // =========================================================================
    // 2. DASHBOARD KPI & O2O REVENUE ATTRIBUTION + EXCEL EXPORT (CN 36)
    // =========================================================================

    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public DashboardKpiReportDto getDashboardKpiReport(
            User admin,
            LocalDate startDate,
            LocalDate endDate,
            Long storeId,
            Long categoryId,
            String orderChannel
    ) {
        storeScopeGuard.requireAdmin(admin);
        ZoneId vnZone = ZoneId.of("Asia/Ho_Chi_Minh");
        LocalDate safeEnd = endDate != null ? endDate : LocalDate.now(vnZone);
        LocalDate safeStart = startDate != null ? startDate : safeEnd.minusDays(30);
        if (safeStart.isAfter(safeEnd)) {
            LocalDate tmp = safeStart;
            safeStart = safeEnd;
            safeEnd = tmp;
        }

        Instant fromTs = safeStart.atStartOfDay(vnZone).toInstant();
        Instant toExclusiveTs = safeEnd.plusDays(1).atStartOfDay(vnZone).toInstant();

        Map<String, Object> baseParams = new HashMap<>();
        baseParams.put("fromTs", Timestamp.from(fromTs));
        baseParams.put("toTs", Timestamp.from(toExclusiveTs));

        StringBuilder filterClause = new StringBuilder(" AND o.is_split_parent = FALSE ");
        if (storeId != null) {
            filterClause.append(" AND o.store_id = :storeId ");
            baseParams.put("storeId", storeId);
        }
        if (orderChannel != null && !orderChannel.isBlank() && !"ALL".equalsIgnoreCase(orderChannel)) {
            filterClause.append(" AND o.order_channel = :channel ");
            baseParams.put("channel", orderChannel.trim().toUpperCase(Locale.ROOT));
        }
        if (categoryId != null) {
            filterClause.append("""
                     AND EXISTS (
                         SELECT 1 FROM order_items oi_cat
                         JOIN product_skus ps_cat ON ps_cat.id = oi_cat.sku_id
                         JOIN products p_cat ON p_cat.id = ps_cat.product_id
                         LEFT JOIN categories c_cat ON c_cat.id = p_cat.category_id
                         WHERE oi_cat.order_id = o.id
                           AND (p_cat.category_id = :catId OR c_cat.parent_id = :catId)
                     )
                    """);
            baseParams.put("catId", categoryId);
        }

        // 1. Thống kê số lượng đơn theo trạng thái
        String countsSql = """
                SELECT
                    COUNT(*) AS total_cnt,
                    COUNT(*) FILTER (WHERE o.order_status IN ('COMPLETED', 'RETURNED_RMA')) AS completed_cnt,
                    COUNT(*) FILTER (WHERE o.order_status = 'CANCELLED') AS cancelled_cnt,
                    COUNT(*) FILTER (WHERE o.order_status NOT IN ('COMPLETED', 'RETURNED_RMA', 'CANCELLED')) AS processing_cnt
                FROM orders o
                WHERE COALESCE(o.completed_at, o.created_at) >= :fromTs
                  AND COALESCE(o.completed_at, o.created_at) < :toTs
                """ + filterClause;

        Query countsQ = entityManager.createNativeQuery(countsSql);
        baseParams.forEach(countsQ::setParameter);
        Object[] cRow = (Object[]) countsQ.getSingleResult();
        long totalOrders = toLong(cRow[0]);
        long completedOrders = toLong(cRow[1]);
        long cancelledOrders = toLong(cRow[2]);
        long processingOrders = toLong(cRow[3]);

        // 2. Tổng doanh thu thuần thực thu (COMPLETED / RETURNED_RMA & PAID / PARTIALLY_REFUNDED & is_split_parent = FALSE)
        String revSql = """
                SELECT
                    COALESCE(SUM(o.total_amount), 0) AS gross_rev,
                    COALESCE(SUM(o.refunded_amount), 0) AS ref_amt,
                    COALESCE(SUM(o.total_amount - o.refunded_amount), 0) AS net_rev,
                    COUNT(o.id) AS valid_rev_orders
                FROM orders o
                WHERE o.order_status IN ('COMPLETED', 'RETURNED_RMA')
                  AND o.payment_status IN ('PAID', 'PARTIALLY_REFUNDED')
                  AND COALESCE(o.completed_at, o.created_at) >= :fromTs
                  AND COALESCE(o.completed_at, o.created_at) < :toTs
                """ + filterClause;

        Query revQ = entityManager.createNativeQuery(revSql);
        baseParams.forEach(revQ::setParameter);
        Object[] rRow = (Object[]) revQ.getSingleResult();
        BigDecimal grossRev = toDecimal(rRow[0]);
        BigDecimal totalRef = toDecimal(rRow[1]);
        BigDecimal netRev = toDecimal(rRow[2]);
        long validRevOrders = toLong(rRow[3]);
        BigDecimal aov = validRevOrders > 0
                ? netRev.divide(BigDecimal.valueOf(validRevOrders), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        // 3. Cơ cấu doanh thu 3 kênh O2O
        String channelSql = """
                SELECT
                    o.order_channel,
                    COUNT(o.id) AS cnt,
                    COALESCE(SUM(o.total_amount - o.refunded_amount), 0) AS net_rev
                FROM orders o
                WHERE o.order_status IN ('COMPLETED', 'RETURNED_RMA')
                  AND o.payment_status IN ('PAID', 'PARTIALLY_REFUNDED')
                  AND COALESCE(o.completed_at, o.created_at) >= :fromTs
                  AND COALESCE(o.completed_at, o.created_at) < :toTs
                """ + filterClause + " GROUP BY o.order_channel ";

        Query chQ = entityManager.createNativeQuery(channelSql);
        baseParams.forEach(chQ::setParameter);
        Map<String, Object[]> chMap = new HashMap<>();
        for (Object[] row : (List<Object[]>) chQ.getResultList()) {
            chMap.put(String.valueOf(row[0]), row);
        }

        List<ChannelRevenueDto> channels = List.of(
                buildChannelDto("DELIVERY", "Giao tận nơi", chMap.get("DELIVERY"), netRev),
                buildChannelDto("CLICK_AND_COLLECT", "Nhận tại cửa hàng", chMap.get("CLICK_AND_COLLECT"), netRev),
                buildChannelDto("IN_STORE_POS", "Bán trực tiếp tại quầy", chMap.get("IN_STORE_POS"), netRev)
        );

        // 4. Chuỗi thời gian theo ngày
        String dailySql = """
                SELECT
                    TO_CHAR(DATE_TRUNC('day', COALESCE(o.completed_at, o.created_at) AT TIME ZONE 'Asia/Ho_Chi_Minh'), 'YYYY-MM-DD') AS r_day,
                    COUNT(o.id) AS cnt,
                    COALESCE(SUM(o.total_amount - o.refunded_amount), 0) AS net_rev
                FROM orders o
                WHERE o.order_status IN ('COMPLETED', 'RETURNED_RMA')
                  AND o.payment_status IN ('PAID', 'PARTIALLY_REFUNDED')
                  AND COALESCE(o.completed_at, o.created_at) >= :fromTs
                  AND COALESCE(o.completed_at, o.created_at) < :toTs
                """ + filterClause + " GROUP BY r_day ORDER BY r_day ASC ";

        Query dailyQ = entityManager.createNativeQuery(dailySql);
        baseParams.forEach(dailyQ::setParameter);
        List<DailyRevenuePointDto> dailySeries = ((List<Object[]>) dailyQ.getResultList()).stream()
                .map(r -> DailyRevenuePointDto.builder()
                        .reportDate(String.valueOf(r[0]))
                        .completedOrdersCount(toLong(r[1]))
                        .realizedRevenue(toDecimal(r[2]))
                        .build())
                .toList();

        // 5. Phân bổ doanh thu chuẩn O2O theo từng Showroom (Delivery -> Fulfillment Store; C&C -> Pickup Store; POS -> Counter Store)
        String branchSql = """
                SELECT
                    s.id,
                    s.code,
                    s.name,
                    COUNT(o.id) AS cnt,
                    COALESCE(SUM(CASE WHEN o.order_channel = 'DELIVERY' THEN (o.total_amount - o.refunded_amount) ELSE 0 END), 0) AS del_rev,
                    COALESCE(SUM(CASE WHEN o.order_channel = 'CLICK_AND_COLLECT' THEN (o.total_amount - o.refunded_amount) ELSE 0 END), 0) AS cc_rev,
                    COALESCE(SUM(CASE WHEN o.order_channel = 'IN_STORE_POS' THEN (o.total_amount - o.refunded_amount) ELSE 0 END), 0) AS pos_rev,
                    COALESCE(SUM(o.total_amount), 0) AS gross_rev,
                    COALESCE(SUM(o.refunded_amount), 0) AS ref_amt,
                    COALESCE(SUM(o.total_amount - o.refunded_amount), 0) AS net_rev
                FROM stores s
                LEFT JOIN orders o ON o.store_id = s.id
                    AND o.order_status IN ('COMPLETED', 'RETURNED_RMA')
                    AND o.payment_status IN ('PAID', 'PARTIALLY_REFUNDED')
                    AND COALESCE(o.completed_at, o.created_at) >= :fromTs
                    AND COALESCE(o.completed_at, o.created_at) < :toTs
                """ + filterClause + (storeId != null ? " WHERE s.id = :storeId " : "") + """
                GROUP BY s.id, s.code, s.name
                ORDER BY net_rev DESC, s.id ASC
                """;

        Query brQ = entityManager.createNativeQuery(branchSql);
        baseParams.forEach(brQ::setParameter);
        List<BranchAttributionDto> branchList = ((List<Object[]>) brQ.getResultList()).stream()
                .map(r -> BranchAttributionDto.builder()
                        .storeId(toLong(r[0]))
                        .storeCode(String.valueOf(r[1]))
                        .storeName(String.valueOf(r[2]))
                        .completedOrdersCount(toLong(r[3]))
                        .deliveryRevenue(toDecimal(r[4]))
                        .clickCollectRevenue(toDecimal(r[5]))
                        .posRevenue(toDecimal(r[6]))
                        .grossRevenue(toDecimal(r[7]))
                        .refundedAmount(toDecimal(r[8]))
                        .realizedRevenue(toDecimal(r[9]))
                        .build())
                .toList();

        // 6. Top 10 SKU bán chạy nhất
        String topSkuSql = """
                SELECT
                    oi.sku_id,
                    COALESCE(oi.sku_code_snapshot, ps.sku_code),
                    oi.product_name_snapshot,
                    oi.sku_name_snapshot,
                    SUM(oi.quantity) AS units_sold,
                    SUM(oi.line_total_amount) AS item_rev
                FROM order_items oi
                JOIN orders o ON o.id = oi.order_id
                JOIN product_skus ps ON ps.id = oi.sku_id
                WHERE o.order_status IN ('COMPLETED', 'RETURNED_RMA')
                  AND o.payment_status IN ('PAID', 'PARTIALLY_REFUNDED')
                  AND COALESCE(o.completed_at, o.created_at) >= :fromTs
                  AND COALESCE(o.completed_at, o.created_at) < :toTs
                """ + filterClause + """
                GROUP BY oi.sku_id, COALESCE(oi.sku_code_snapshot, ps.sku_code), oi.product_name_snapshot, oi.sku_name_snapshot
                ORDER BY units_sold DESC, item_rev DESC
                LIMIT 10
                """;

        Query topQ = entityManager.createNativeQuery(topSkuSql);
        baseParams.forEach(topQ::setParameter);
        List<TopSellingSkuDto> topSkus = ((List<Object[]>) topQ.getResultList()).stream()
                .map(r -> TopSellingSkuDto.builder()
                        .skuId(toLong(r[0]))
                        .skuCode(String.valueOf(r[1]))
                        .productName(String.valueOf(r[2]))
                        .skuName(String.valueOf(r[3]))
                        .unitsSold(toLong(r[4]))
                        .revenue(toDecimal(r[5]))
                        .build())
                .toList();

        // 7. Danh sách các SKU chạm ngưỡng cảnh báo tồn thấp / hết hàng
        List<LowStockAlertItemDto> lowStockAlerts = storeInventoryRepository.findDetailedByOptionalStoreId(storeId).stream()
                .filter(si -> Boolean.TRUE.equals(si.getStore().getIsActive())
                        && Boolean.TRUE.equals(si.getSku().getIsActive())
                        && si.getAvailableQuantity() <= si.getLowStockThreshold())
                .sorted(Comparator.comparingInt(StoreInventory::getAvailableQuantity))
                .limit(20)
                .map(si -> LowStockAlertItemDto.builder()
                        .storeId(si.getStore().getId())
                        .storeName(si.getStore().getName())
                        .skuId(si.getSku().getId())
                        .skuCode(si.getSku().getSkuCode())
                        .productName(si.getSku().getProduct().getName())
                        .skuName(si.getSku().getName())
                        .physicalQuantity(si.getQuantity())
                        .reservedQuantity(si.getReservedQuantity())
                        .availableQuantity(si.getAvailableQuantity())
                        .lowStockThreshold(si.getLowStockThreshold())
                        .build())
                .toList();

        double compRate = totalOrders > 0 ? Math.round((completedOrders * 1000.0) / totalOrders) / 10.0 : 0.0;
        double cancRate = totalOrders > 0 ? Math.round((cancelledOrders * 1000.0) / totalOrders) / 10.0 : 0.0;

        return DashboardKpiReportDto.builder()
                .fromDate(safeStart.toString())
                .toDate(safeEnd.toString())
                .realizedNetRevenue(netRev)
                .grossRevenue(grossRev)
                .totalRefundedAmount(totalRef)
                .averageOrderValue(aov)
                .totalOrdersCount(totalOrders)
                .completedOrdersCount(completedOrders)
                .processingOrdersCount(processingOrders)
                .cancelledOrdersCount(cancelledOrders)
                .completionRatePercent(compRate)
                .cancelRatePercent(cancRate)
                .channelBreakdown(channels)
                .dailySeries(dailySeries)
                .branchAttributions(branchList)
                .topSellingSkus(topSkus)
                .lowStockAlerts(lowStockAlerts)
                .build();
    }

    @Transactional(readOnly = true)
    public byte[] exportDashboardExcel(
            User admin,
            LocalDate startDate,
            LocalDate endDate,
            Long storeId,
            Long categoryId,
            String orderChannel
    ) {
        DashboardKpiReportDto report = getDashboardKpiReport(admin, startDate, endDate, storeId, categoryId, orderChannel);

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = wb.createCellStyle();
            Font boldFont = wb.createFont();
            boldFont.setBold(true);
            headerStyle.setFont(boldFont);

            // Sheet 1: Tổng quan KPI & Kênh O2O
            Sheet s1 = wb.createSheet("TongQuan_KPI_O2O");
            int r = 0;
            Row titleRow = s1.createRow(r++);
            titleRow.createCell(0).setCellValue("BÁO CÁO DOANH THU PHÂN BỔ CHUỖI O2O (" + report.getFromDate() + " đến " + report.getToDate() + ")");
            r++;

            Object[][] summaryPairs = new Object[][]{
                    {"Doanh thu thuần thực thu (VNĐ)", report.getRealizedNetRevenue().doubleValue()},
                    {"Tổng doanh thu gộp trước hoàn (VNĐ)", report.getGrossRevenue().doubleValue()},
                    {"Tổng tiền đã hoàn trả (VNĐ)", report.getTotalRefundedAmount().doubleValue()},
                    {"Giá trị đơn trung bình AOV (VNĐ)", report.getAverageOrderValue().doubleValue()},
                    {"Tổng số đơn phát sinh", report.getTotalOrdersCount()},
                    {"Đơn hoàn tất", report.getCompletedOrdersCount()},
                    {"Đơn đang xử lý", report.getProcessingOrdersCount()},
                    {"Đơn đã hủy", report.getCancelledOrdersCount()}
            };
            for (Object[] pair : summaryPairs) {
                Row row = s1.createRow(r++);
                row.createCell(0).setCellValue(String.valueOf(pair[0]));
                if (pair[1] instanceof Number num) {
                    row.createCell(1).setCellValue(num.doubleValue());
                }
            }

            r++;
            Row chHdr = s1.createRow(r++);
            String[] chCols = {"Kênh bán hàng O2O", "Số đơn hoàn tất", "Doanh thu thuần (VNĐ)", "Tỷ trọng (%)"};
            for (int c = 0; c < chCols.length; c++) {
                Cell cell = chHdr.createCell(c);
                cell.setCellValue(chCols[c]);
                cell.setCellStyle(headerStyle);
            }
            for (ChannelRevenueDto ch : report.getChannelBreakdown()) {
                Row row = s1.createRow(r++);
                row.createCell(0).setCellValue(ch.getChannelLabel());
                row.createCell(1).setCellValue(ch.getOrdersCount());
                row.createCell(2).setCellValue(ch.getRealizedRevenue().doubleValue());
                row.createCell(3).setCellValue(ch.getRevenueSharePercent());
            }

            // Sheet 2: Phân bổ Doanh thu theo Chi nhánh Showroom
            Sheet s2 = wb.createSheet("PhanBo_ChiNhanh");
            Row bHdr = s2.createRow(0);
            String[] bCols = {"Mã Shop", "Tên Showroom", "Số đơn hoàn tất", "Giao tận nơi (VNĐ)", "Click & Collect (VNĐ)", "Bán tại quầy POS (VNĐ)", "Hoàn trả (VNĐ)", "Doanh thu thuần O2O (VNĐ)"};
            for (int c = 0; c < bCols.length; c++) {
                Cell cell = bHdr.createCell(c);
                cell.setCellValue(bCols[c]);
                cell.setCellStyle(headerStyle);
            }
            int brIdx = 1;
            for (BranchAttributionDto b : report.getBranchAttributions()) {
                Row row = s2.createRow(brIdx++);
                row.createCell(0).setCellValue(b.getStoreCode());
                row.createCell(1).setCellValue(b.getStoreName());
                row.createCell(2).setCellValue(b.getCompletedOrdersCount());
                row.createCell(3).setCellValue(b.getDeliveryRevenue().doubleValue());
                row.createCell(4).setCellValue(b.getClickCollectRevenue().doubleValue());
                row.createCell(5).setCellValue(b.getPosRevenue().doubleValue());
                row.createCell(6).setCellValue(b.getRefundedAmount().doubleValue());
                row.createCell(7).setCellValue(b.getRealizedRevenue().doubleValue());
            }

            // Sheet 3: Top SKU bán chạy & Cảnh báo tồn kho thấp
            Sheet s3 = wb.createSheet("TopSKU_CanhBaoTon");
            Row tHdr = s3.createRow(0);
            String[] tCols = {"Mã SKU", "Sản phẩm", "Phiên bản", "Số lượng bán", "Doanh thu dòng hàng (VNĐ)"};
            for (int c = 0; c < tCols.length; c++) {
                Cell cell = tHdr.createCell(c);
                cell.setCellValue(tCols[c]);
                cell.setCellStyle(headerStyle);
            }
            int tIdx = 1;
            for (TopSellingSkuDto t : report.getTopSellingSkus()) {
                Row row = s3.createRow(tIdx++);
                row.createCell(0).setCellValue(t.getSkuCode());
                row.createCell(1).setCellValue(t.getProductName());
                row.createCell(2).setCellValue(t.getSkuName());
                row.createCell(3).setCellValue(t.getUnitsSold());
                row.createCell(4).setCellValue(t.getRevenue().doubleValue());
            }

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể xuất tệp báo cáo Excel.");
        }
    }

    private ChannelRevenueDto buildChannelDto(String code, String label, Object[] row, BigDecimal totalNetRev) {
        long cnt = row != null ? toLong(row[1]) : 0L;
        BigDecimal rev = row != null ? toDecimal(row[2]) : BigDecimal.ZERO;
        double share = totalNetRev.compareTo(BigDecimal.ZERO) > 0
                ? rev.multiply(new BigDecimal("100")).divide(totalNetRev, 1, RoundingMode.HALF_UP).doubleValue()
                : 0.0;
        return ChannelRevenueDto.builder()
                .orderChannel(code)
                .channelLabel(label)
                .ordersCount(cnt)
                .realizedRevenue(rev)
                .revenueSharePercent(share)
                .build();
    }

    private Customer360SummaryItemDto mapCustomerSummaryRow(Object[] r) {
        String phone = r[2] != null ? String.valueOf(r[2]) : null;
        String googleSub = r[5] != null ? String.valueOf(r[5]) : null;
        String accType = (googleSub != null && !googleSub.isBlank()) || phone == null ? "GOOGLE" : "PHONE";
        Instant memberSince = r[17] instanceof Instant inst
                ? inst
                : (r[17] instanceof Timestamp ts ? ts.toInstant() : Instant.now());

        return Customer360SummaryItemDto.builder()
                .userId(toLong(r[0]))
                .fullName(String.valueOf(r[1]))
                .accountType(accType)
                .phoneNumber(phone)
                .email(r[3] != null ? String.valueOf(r[3]) : null)
                .status(String.valueOf(r[4]))
                .loyaltyTierCode(r[6] != null ? String.valueOf(r[6]) : "STANDARD")
                .loyaltyTierName(r[7] != null ? String.valueOf(r[7]) : "Thành viên Chuẩn")
                .loyaltyPoints((int) toLong(r[8]))
                .lifetimeSpend(toDecimal(r[9]))
                .annualSpend(toDecimal(r[10]))
                .completedOrdersCount((int) toLong(r[11]))
                .cancelledOrdersCount((int) toLong(r[12]))
                .cancelRatePercent(toDecimal(r[13]))
                .ownedDevicesCount(toLong(r[14]))
                .customerTags(r[15] != null ? String.valueOf(r[15]) : null)
                .internalCareNotes(r[16] != null ? String.valueOf(r[16]) : null)
                .memberSince(memberSince)
                .build();
    }

    private static long toLong(Object o) {
        return o instanceof Number n ? n.longValue() : 0L;
    }

    private static BigDecimal toDecimal(Object o) {
        if (o instanceof BigDecimal bd) return bd.setScale(2, RoundingMode.HALF_UP);
        if (o instanceof Number n) return BigDecimal.valueOf(n.doubleValue()).setScale(2, RoundingMode.HALF_UP);
        return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }
}
