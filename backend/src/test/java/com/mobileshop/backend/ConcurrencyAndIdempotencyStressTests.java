package com.mobileshop.backend;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.service.OrderService;
import com.mobileshop.backend.service.PosService;
import com.mobileshop.backend.service.SepayWebhookService;
import com.mobileshop.backend.service.Shipping3plService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Kiểm thử đồng thời đa luồng thực tế (Multi-threaded Concurrency & Idempotency Stress Tests)
 * KHÔNG đặt @Transactional ở mức class để các luồng song song thực sự tranh chấp khóa dòng
 * PESSIMISTIC_WRITE dưới PostgreSQL 17, và dọn sạch 100% bản ghi tạm trong @AfterEach.
 */
@SpringBootTest
@ActiveProfiles("test")
class ConcurrencyAndIdempotencyStressTests {

    @Autowired
    private OrderService orderService;

    @Autowired
    private Shipping3plService shipping3plService;

    @Autowired
    private PosService posService;

    @Autowired
    private SepayWebhookService sepayWebhookService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private StoreRepository storeRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductSkuRepository productSkuRepository;

    @Autowired
    private StoreInventoryRepository storeInventoryRepository;

    @Autowired
    private VoucherRepository voucherRepository;

    @Autowired
    private FlashSaleCampaignRepository flashSaleCampaignRepository;

    @Autowired
    private FlashSaleItemRepository flashSaleItemRepository;

    @Autowired
    private ShipmentRepository shipmentRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Value("${vietqr.bank-id:BIDV}")
    private String testBankId;

    @Value("${vietqr.account-no:96247TESTVA001}")
    private String testAccountNo;

    private final List<Long> createdOrderIds = new CopyOnWriteArrayList<>();
    private final List<Long> createdUserIds = new CopyOnWriteArrayList<>();
    private final List<Long> createdSkuIds = new CopyOnWriteArrayList<>();
    private final List<Long> createdVoucherIds = new CopyOnWriteArrayList<>();
    private final List<Long> createdCampaignIds = new CopyOnWriteArrayList<>();

    @AfterEach
    void cleanUpIsolatedTestRecords() {
        for (Long orderId : createdOrderIds) {
            jdbcTemplate.update("DELETE FROM shipment_tracking_logs WHERE shipment_id IN (SELECT id FROM shipments WHERE order_id = ?)", orderId);
            jdbcTemplate.update("DELETE FROM shipments WHERE order_id = ?", orderId);
            jdbcTemplate.update("DELETE FROM sepay_webhook_events WHERE matched_order_id = ?", orderId);
            jdbcTemplate.update("DELETE FROM payment_transactions WHERE order_id = ?", orderId);
            jdbcTemplate.update("DELETE FROM voucher_usages WHERE order_id = ?", orderId);
            jdbcTemplate.update("DELETE FROM loyalty_point_transactions WHERE order_id = ?", orderId);
            jdbcTemplate.update("DELETE FROM order_status_histories WHERE order_id = ?", orderId);
            jdbcTemplate.update("DELETE FROM order_items WHERE order_id = ?", orderId);
            jdbcTemplate.update("DELETE FROM inventory_transactions WHERE reference_type = 'ORDER' AND reference_id = ?", orderId);
            jdbcTemplate.update("DELETE FROM orders WHERE id = ?", orderId);
        }
        createdOrderIds.clear();

        for (Long campaignId : createdCampaignIds) {
            jdbcTemplate.update("DELETE FROM flash_sale_items WHERE campaign_id = ?", campaignId);
            jdbcTemplate.update("DELETE FROM flash_sale_campaigns WHERE id = ?", campaignId);
        }
        createdCampaignIds.clear();

        for (Long voucherId : createdVoucherIds) {
            jdbcTemplate.update("DELETE FROM voucher_usages WHERE voucher_id = ?", voucherId);
            jdbcTemplate.update("DELETE FROM vouchers WHERE id = ?", voucherId);
        }
        createdVoucherIds.clear();

        for (Long skuId : createdSkuIds) {
            jdbcTemplate.update("DELETE FROM inventory_transactions WHERE sku_id = ?", skuId);
            jdbcTemplate.update("DELETE FROM store_inventories WHERE sku_id = ?", skuId);
            jdbcTemplate.update("DELETE FROM product_skus WHERE id = ?", skuId);
        }
        createdSkuIds.clear();

        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM user_notifications WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdUserIds.clear();
    }

    private List<User> createTempCustomers(int count) {
        List<User> list = new ArrayList<>();
        long suffixBase = System.nanoTime() % 10_000_000L;
        for (int i = 0; i < count; i++) {
            String phone = String.format("094%07d", (suffixBase + i) % 10_000_000L);
            User u = userRepository.save(User.builder()
                    .fullName("Khách Đồng Thời #" + i)
                    .phoneNumber(phone)
                    .isPhoneVerified(true)
                    .role(Role.CUSTOMER)
                    .status(UserStatus.ACTIVE)
                    .build());
            createdUserIds.add(u.getId());
            list.add(u);
        }
        return list;
    }

    private ProductSku createTempAccessorySkuWithStock(int stockAtStore1) {
        Store store1 = storeRepository.findById(1L).orElseThrow();
        Product accProduct = productRepository.findAll().stream()
                .filter(p -> "ACCESSORY".equals(p.getProductType()) && Boolean.TRUE.equals(p.getIsActive()))
                .findFirst().orElseThrow();

        ProductSku sku = productSkuRepository.save(ProductSku.builder()
                .product(accProduct)
                .skuCode("CONC-SKU-" + System.nanoTime())
                .name("Phụ kiện Stress Test")
                .listPrice(new BigDecimal("500000"))
                .salePrice(new BigDecimal("400000"))
                .weightGrams(100)
                .isActive(true)
                .build());
        createdSkuIds.add(sku.getId());

        storeInventoryRepository.save(StoreInventory.builder()
                .store(store1)
                .sku(sku)
                .quantity(stockAtStore1)
                .reservedQuantity(0)
                .transferHoldQuantity(0)
                .build());
        return sku;
    }

    @Test
    @DisplayName("Đồng thời #1 (Anti-Overselling): 6 luồng cùng đặt mua chiếc cuối cùng (available = 1) -> Đúng 1 đơn thành công, không âm kho")
    void concurrentCheckoutLastUnitShouldNeverOversell() throws Exception {
        ProductSku sku = createTempAccessorySkuWithStock(1);
        List<User> customers = createTempCustomers(6);

        ExecutorService pool = Executors.newFixedThreadPool(6);
        CountDownLatch ready = new CountDownLatch(6);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        for (User buyer : customers) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    start.await(5, TimeUnit.SECONDS);
                    OrderService.PlaceDeliveryOrderRequest req = new OrderService.PlaceDeliveryOrderRequest();
                    req.setOrderChannel("CLICK_AND_COLLECT");
                    req.setPickupStoreId(1L);
                    req.setRecipientName(buyer.getFullName());
                    req.setRecipientPhone(buyer.getPhoneNumber());
                    req.setPaymentMethod("COD");
                    req.setItems(List.of(new OrderService.RequestedSkuQty(sku.getId(), 1)));

                    OrderService.OrderDetailDto created = orderService.placeDeliveryOrder(buyer, req);
                    createdOrderIds.add(created.getId());
                    successCount.incrementAndGet();
                } catch (Exception ex) {
                    conflictCount.incrementAndGet();
                }
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(5);

        StoreInventory finalInv = storeInventoryRepository.findByStore_IdAndSku_Id(1L, sku.getId()).orElseThrow();
        assertThat(finalInv.getReservedQuantity()).isEqualTo(1);
        assertThat(finalInv.getAvailableQuantity()).isZero();
    }

    @Test
    @DisplayName("Đồng thời #2 (Flash Sale Quota & Voucher Quota): 6 luồng tranh 2 suất Flash Sale & 2 lượt Voucher -> Không vượt định mức")
    void concurrentFlashSaleAndVoucherQuotaShouldNeverOverflow() throws Exception {
        ProductSku sku = createTempAccessorySkuWithStock(10);
        List<User> customers = createTempCustomers(6);

        FlashSaleCampaign campaign = flashSaleCampaignRepository.save(FlashSaleCampaign.builder()
                .name("Stress Test Flash Sale")
                .startAt(Instant.now().minusSeconds(600))
                .endAt(Instant.now().plusSeconds(3600))
                .status("ACTIVE")
                .build());
        createdCampaignIds.add(campaign.getId());

        FlashSaleItem fsItem = flashSaleItemRepository.save(FlashSaleItem.builder()
                .campaign(campaign)
                .sku(sku)
                .flashSalePrice(new BigDecimal("250000"))
                .quotaQuantity(2)
                .soldQuantity(0)
                .maxPerCustomer((short) 1)
                .build());

        Voucher voucher = voucherRepository.save(Voucher.builder()
                .code("CONCVOUCHER" + (System.nanoTime() % 100000))
                .name("Voucher giới hạn 2 lượt")
                .discountType("FIXED_AMOUNT")
                .discountValue(new BigDecimal("50000"))
                .minOrderAmount(new BigDecimal("100000"))
                .totalQuota(2)
                .usedCount(0)
                .usageLimitPerUser((short) 1)
                .startAt(Instant.now().minusSeconds(600))
                .endAt(Instant.now().plusSeconds(3600))
                .isActive(true)
                .build());
        createdVoucherIds.add(voucher.getId());

        ExecutorService pool = Executors.newFixedThreadPool(6);
        CountDownLatch ready = new CountDownLatch(6);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        for (User buyer : customers) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    start.await(5, TimeUnit.SECONDS);
                    OrderService.PlaceDeliveryOrderRequest req = new OrderService.PlaceDeliveryOrderRequest();
                    req.setOrderChannel("CLICK_AND_COLLECT");
                    req.setPickupStoreId(1L);
                    req.setRecipientName(buyer.getFullName());
                    req.setRecipientPhone(buyer.getPhoneNumber());
                    req.setPaymentMethod("COD");
                    req.setApplyFlashSale(true);
                    req.setVoucherCode(voucher.getCode());
                    req.setItems(List.of(new OrderService.RequestedSkuQty(sku.getId(), 1)));

                    OrderService.OrderDetailDto created = orderService.placeDeliveryOrder(buyer, req);
                    createdOrderIds.add(created.getId());
                    successCount.incrementAndGet();
                } catch (Exception ignored) {
                }
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        assertThat(successCount.get()).isEqualTo(2);
        FlashSaleItem afterFs = flashSaleItemRepository.findById(fsItem.getId()).orElseThrow();
        Voucher afterVoucher = voucherRepository.findById(voucher.getId()).orElseThrow();
        assertThat(afterFs.getSoldQuantity()).isEqualTo(2);
        assertThat(afterVoucher.getUsedCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("Đồng thời #3 (Duplicate SePay VietQR Webhook & 3PL Webhook): 5 luồng bắn trùng mã giao dịch cùng lúc -> Xử lý đúng 1 lần duy nhất")
    void concurrentDuplicatePaymentIpnAnd3plWebhookShouldBeIdempotent() throws Exception {
        ProductSku sku = createTempAccessorySkuWithStock(3);
        User buyer = createTempCustomers(1).get(0);

        OrderService.PlaceDeliveryOrderRequest req = new OrderService.PlaceDeliveryOrderRequest();
        req.setOrderChannel("DELIVERY");
        req.setPreferredStoreId(1L);
        req.setRecipientName(buyer.getFullName());
        req.setRecipientPhone(buyer.getPhoneNumber());
        req.setProvince("TP. Hồ Chí Minh");
        req.setDistrict("Quận 1");
        req.setWard("Phường Bến Nghé");
        req.setStreetAddress("10 Đồng Khởi");
        req.setLatitude(10.775);
        req.setLongitude(106.703);
        req.setPaymentMethod("VIETQR");
        req.setItems(List.of(new OrderService.RequestedSkuQty(sku.getId(), 1)));

        OrderService.OrderDetailDto created = orderService.placeDeliveryOrder(buyer, req);
        createdOrderIds.add(created.getId());

        long vnd = created.getTotalAmount().longValue();
        long sharedSepayId = System.nanoTime() % 1_000_000_000L;
        String strippedCode = created.getOrderCode().replace("-", "");
        Map<String, Object> sepayPayload = Map.of(
                "id", sharedSepayId,
                "gateway", testBankId,
                "accountNumber", "8921020038",
                "subAccount", testAccountNo,
                "transferType", "in",
                "transferAmount", vnd,
                "content", "BIDV " + strippedCode + " chuyen khoan giao tan noi",
                "referenceCode", "FT-CONC-DEL-" + sharedSepayId
        );

        ExecutorService pool = Executors.newFixedThreadPool(5);
        CountDownLatch ready = new CountDownLatch(5);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger firstProcessedCount = new AtomicInteger(0);
        AtomicInteger duplicateCount = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    start.await(5, TimeUnit.SECONDS);
                    SepayWebhookService.SepayWebhookResponse res = sepayWebhookService.processWebhook(
                            "Apikey test-only-sepay-webhook-api-key-2026",
                            sepayPayload
                    );
                    if (Boolean.TRUE.equals(res.getIdempotentDuplicate())) {
                        duplicateCount.incrementAndGet();
                    } else {
                        firstProcessedCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }

        assertThat(firstProcessedCount.get()).isEqualTo(1);
        assertThat(duplicateCount.get()).isEqualTo(4);

        // Đẩy đơn sang 3PL rồi bắn đồng thời 5 Webhook trùng webhook_event_id
        User admin = userRepository.findByPhoneNumber("0901000001").orElseThrow();
        Shipping3plService.Push3plOrderRequest pushReq = new Shipping3plService.Push3plOrderRequest();
        pushReq.setCarrierCode("GHN");
        pushReq.setMarkOrderShipping(true);
        OrderService.OrderDetailDto shipped = shipping3plService.pushOrderTo3plCarrier(admin, created.getId(), pushReq);
        String trackingCode = shipped.getShipment().getTrackingCode();

        String sharedEventId = "EVT-CONC-" + System.nanoTime();
        Map<String, Object> webhookPayload = Map.of(
                "webhook_event_id", sharedEventId,
                "tracking_code", trackingCode,
                "status", "delivered",
                "location", "Giao đồng thời kiểm thử"
        );

        CountDownLatch wReady = new CountDownLatch(5);
        CountDownLatch wStart = new CountDownLatch(1);
        AtomicInteger webhookFirst = new AtomicInteger(0);
        AtomicInteger webhookDup = new AtomicInteger(0);
        List<Future<?>> wFutures = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            wFutures.add(pool.submit(() -> {
                wReady.countDown();
                try {
                    wStart.await(5, TimeUnit.SECONDS);
                    Shipping3plService.WebhookAckDto ack = shipping3plService.handleCarrierWebhook(
                            "GHN", "test-only-local-3pl-webhook-key-2026", webhookPayload);
                    if (ack.isIdempotentDuplicate()) {
                        webhookDup.incrementAndGet();
                    } else {
                        webhookFirst.incrementAndGet();
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }

        wReady.await(5, TimeUnit.SECONDS);
        wStart.countDown();
        for (Future<?> f : wFutures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        assertThat(webhookFirst.get()).isEqualTo(1);
        assertThat(webhookDup.get()).isEqualTo(4);
    }

    @Test
    @DisplayName("Đồng thời #4 (Duplicate SePay VietQR Webhook trên POS): 5 luồng bắn trùng giao dịch SePay -> Xuất kho & cộng điểm đúng 1 lần")
    void concurrentDuplicateSepayVietQrWebhookOnPosOrderShouldBeIdempotent() throws Exception {
        ProductSku sku = createTempAccessorySkuWithStock(4);
        User buyer = createTempCustomers(1).get(0);
        User staff = userRepository.findByPhoneNumber("0902000001").orElseThrow();

        PosService.PosOrderItemRequest itemReq = new PosService.PosOrderItemRequest();
        itemReq.setSkuId(sku.getId());
        itemReq.setQuantity(1);

        PosService.CreatePosOrderRequest posReq = new PosService.CreatePosOrderRequest();
        posReq.setStoreId(1L);
        posReq.setCustomerIdentifier(buyer.getPhoneNumber());
        posReq.setCustomerName(buyer.getFullName());
        posReq.setCustomerPhone(buyer.getPhoneNumber());
        posReq.setPaymentMethod("VIETQR");
        posReq.setItems(List.of(itemReq));

        OrderService.OrderDetailDto createdPos = posService.createPosOrder(staff, posReq);
        createdOrderIds.add(createdPos.getId());
        assertThat(createdPos.getOrderStatus()).isEqualTo("PENDING");
        assertThat(createdPos.getPaymentStatus()).isEqualTo("UNPAID");

        long vnd = createdPos.getTotalAmount().longValue();
        long sharedSepayId = System.nanoTime() % 1_000_000_000L;
        String strippedCode = createdPos.getOrderCode().replace("-", "");

        Map<String, Object> sepayPayload = Map.of(
                "id", sharedSepayId,
                "gateway", testBankId,
                "accountNumber", "8921020038",
                "subAccount", testAccountNo,
                "transferType", "in",
                "transferAmount", vnd,
                "content", "BIDV " + strippedCode + " chuyen khoan tai quay",
                "referenceCode", "FT-POS-" + sharedSepayId
        );

        ExecutorService pool = Executors.newFixedThreadPool(5);
        CountDownLatch ready = new CountDownLatch(5);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger firstCount = new AtomicInteger(0);
        AtomicInteger dupCount = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    start.await(5, TimeUnit.SECONDS);
                    SepayWebhookService.SepayWebhookResponse res = sepayWebhookService.processWebhook(
                            "Apikey test-only-sepay-webhook-api-key-2026",
                            sepayPayload
                    );
                    if (Boolean.TRUE.equals(res.getIdempotentDuplicate())) {
                        dupCount.incrementAndGet();
                    } else {
                        firstCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        assertThat(firstCount.get()).isEqualTo(1);
        assertThat(dupCount.get()).isEqualTo(4);

        StoreInventory afterInv = storeInventoryRepository.findByStore_IdAndSku_Id(1L, sku.getId()).orElseThrow();
        assertThat(afterInv.getQuantity()).isEqualTo(3);
        assertThat(afterInv.getReservedQuantity()).isEqualTo(0);
    }

    @Test
    @DisplayName("Đồng thời #5 (Phương thức 4 Race Condition): Webhook SePay và Nhân viên xác nhận tiền mặt chạy song song -> Chỉ thu 1 lần, không ghi trùng")
    void concurrentMethod4WebhookVsStaffCashConfirmShouldRecordExactlyOneSuccessPayment() throws Exception {
        ProductSku sku = createTempAccessorySkuWithStock(3);
        User buyer = createTempCustomers(1).get(0);
        User staff = userRepository.findByPhoneNumber("0902000001").orElseThrow();

        OrderService.PlaceDeliveryOrderRequest req = new OrderService.PlaceDeliveryOrderRequest();
        req.setOrderChannel("CLICK_AND_COLLECT");
        req.setPickupStoreId(1L);
        req.setRecipientName(buyer.getFullName());
        req.setRecipientPhone(buyer.getPhoneNumber());
        req.setPaymentMethod("COD");
        req.setItems(List.of(new OrderService.RequestedSkuQty(sku.getId(), 1)));

        OrderService.OrderDetailDto created = orderService.placeDeliveryOrder(buyer, req);
        createdOrderIds.add(created.getId());

        long vnd = created.getTotalAmount().longValue();
        long uniqueSepayId = System.nanoTime() % 1_000_000_000L;
        Map<String, Object> sepayPayload = Map.of(
                "id", uniqueSepayId,
                "gateway", testBankId,
                "accountNumber", "8921020038",
                "subAccount", testAccountNo,
                "transferType", "in",
                "transferAmount", vnd,
                "content", "BIDV " + created.getOrderCode().replace("-", "") + " tai quay",
                "referenceCode", "FT-M4-RACE-" + uniqueSepayId
        );

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Future<SepayWebhookService.SepayWebhookResponse> webhookFuture = pool.submit(() -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            return sepayWebhookService.processWebhook(
                    "Apikey test-only-sepay-webhook-api-key-2026",
                    sepayPayload
            );
        });

        Future<OrderService.ConfirmCashPaymentResponse> cashFuture = pool.submit(() -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            return orderService.confirmInStoreCashPayment(
                    staff, created.getId(), new OrderService.ConfirmCashPaymentRequest()
            );
        });

        ready.await(5, TimeUnit.SECONDS);
        start.countDown();

        SepayWebhookService.SepayWebhookResponse whRes = webhookFuture.get(15, TimeUnit.SECONDS);
        OrderService.ConfirmCashPaymentResponse cashRes = cashFuture.get(15, TimeUnit.SECONDS);
        pool.shutdownNow();

        // Một bên thắng ghi PAID, bên còn lại nhận biết đã PAID và không ghi nhận lần thu thứ hai!
        boolean webhookWon = "PAID".equals(whRes.getResolution()) && cashRes.isAlreadyPaid();
        boolean cashWon = !cashRes.isAlreadyPaid()
                && "ORDER_ALREADY_PAID_RECORDED_FOR_REVIEW".equals(whRes.getResolution());
        assertThat(webhookWon || cashWon).isTrue();

        OrderService.OrderDetailDto finalDetail = orderService.getManagedOrderDetail(staff, created.getId());
        assertThat(finalDetail.getPaymentStatus()).isEqualTo("PAID");
        if (webhookWon) {
            assertThat(finalDetail.getActualPaymentMethod()).isEqualTo("BANK_TRANSFER");
        } else {
            assertThat(finalDetail.getActualPaymentMethod()).isEqualTo("CASH");
            assertThat(finalDetail.getPaymentConfirmedByUserId()).isEqualTo(staff.getId());
        }

        Integer successTxCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payment_transactions WHERE order_id = ? AND status = 'SUCCESS'",
                Integer.class,
                created.getId()
        );
        assertThat(successTxCount).isEqualTo(1);
    }
}
