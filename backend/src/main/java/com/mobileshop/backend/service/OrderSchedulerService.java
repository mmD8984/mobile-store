package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.Order;
import com.mobileshop.backend.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * CN 30: Tiến trình ngầm tự động (Spring @Scheduled Background Jobs) giải phóng tồn treo:
 * 1. Quét mỗi 5 phút: Hủy các đơn thanh toán Online quá 15 phút vẫn UNPAID -> hoàn trả reserved_quantity, Voucher & điểm.
 * 2. Quét mỗi 15 phút: Hủy các đơn Click & Collect quá 24 giờ khách không đến nhận -> gỡ N mã IMEI về IN_STOCK,
 *    nhả reserved_quantity và chuyển REFUND_PENDING nếu khách đã thanh toán trước.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OrderSchedulerService {

    private final OrderRepository orderRepository;
    private final OrderService orderService;

    @Scheduled(fixedDelayString = "${scheduler.online-payment-sweep-ms:300000}", initialDelayString = "${scheduler.initial-delay-ms:60000}")
    public int sweepExpiredOnlinePaymentOrders() {
        Instant now = Instant.now();
        List<Order> expired = orderRepository.findExpiredUnpaidOnlineOrders(now).stream()
                .filter(o -> o.getParentOrderId() == null)
                .toList();

        int cancelledCount = 0;
        for (Order candidate : expired) {
            try {
                boolean ok = orderService.cancelExpiredOrderByCronjob(
                        candidate.getId(),
                        "Hệ thống tự động hủy đơn và giải phóng tồn kho do quá thời hạn 15 phút chờ thanh toán trực tuyến"
                );
                if (ok) cancelledCount++;
            } catch (Exception e) {
                log.warn("[CRON_PAYMENT_TIMEOUT] Không thể tự động hủy đơn {}: {}", candidate.getOrderCode(), e.getMessage());
            }
        }
        if (cancelledCount > 0) {
            log.info("[CRON_PAYMENT_TIMEOUT] Đã thu hồi tồn kho cho {} đơn quá hạn thanh toán 15 phút.", cancelledCount);
        }
        return cancelledCount;
    }

    @Scheduled(fixedDelayString = "${scheduler.click-collect-sweep-ms:900000}", initialDelayString = "${scheduler.initial-delay-ms:90000}")
    public int sweepExpiredClickAndCollectOrders() {
        Instant now = Instant.now();
        List<Order> expired = orderRepository.findExpiredClickAndCollectOrders(now);

        int cancelledCount = 0;
        for (Order candidate : expired) {
            try {
                boolean ok = orderService.cancelExpiredOrderByCronjob(
                        candidate.getId(),
                        "Hệ thống tự động hủy đơn Click & Collect và hoàn kho do quá thời hạn 24 giờ giữ hàng tại cửa hàng"
                );
                if (ok) cancelledCount++;
            } catch (Exception e) {
                log.warn("[CRON_CLICK_COLLECT_TIMEOUT] Không thể tự động hủy đơn {}: {}", candidate.getOrderCode(), e.getMessage());
            }
        }
        if (cancelledCount > 0) {
            log.info("[CRON_CLICK_COLLECT_TIMEOUT] Đã thu hồi tồn kho & gỡ IMEI cho {} đơn Click & Collect quá 24 giờ.", cancelledCount);
        }
        return cancelledCount;
    }
}
