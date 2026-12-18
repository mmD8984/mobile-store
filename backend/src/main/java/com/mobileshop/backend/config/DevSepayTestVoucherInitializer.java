package com.mobileshop.backend.config;

import com.mobileshop.backend.entity.Voucher;
import com.mobileshop.backend.repository.VoucherRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Khởi tạo tự động mã ưu đãi SEPAY2K chỉ trong môi trường phát triển (dev)
 * giúp đưa đơn phụ kiện cáp sạc 129.000đ (nhận tại cửa hàng / POS) về đúng 2.000đ
 * để kiểm thử chuyển tiền thật qua SePay VietQR mà không sửa dữ liệu 100 sản phẩm chuẩn hóa.
 */
@Component
@Profile("dev")
@RequiredArgsConstructor
@Slf4j
public class DevSepayTestVoucherInitializer implements ApplicationRunner {

    private static final String TEST_VOUCHER_CODE = "SEPAY2K";

    private final VoucherRepository voucherRepository;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Instant now = Instant.now();
        Voucher voucher = voucherRepository.findByCodeIgnoreCase(TEST_VOUCHER_CODE)
                .orElseGet(() -> Voucher.builder()
                        .code(TEST_VOUCHER_CODE)
                        .usedCount(0)
                        .build());

        voucher.setName("Ưu đãi thử nghiệm thanh toán SePay VietQR (Đưa cáp 129K về 2K)");
        voucher.setDescription("Mã ưu đãi dành riêng cho môi trường DEV để thử chuyển khoản thật 2.000đ qua SePay VietQR.");
        voucher.setDiscountType("FIXED_AMOUNT");
        voucher.setDiscountValue(new BigDecimal("127000.00"));
        voucher.setMaxDiscountAmount(new BigDecimal("127000.00"));
        voucher.setMinOrderAmount(new BigDecimal("100000.00"));
        voucher.setTotalQuota(1000);
        voucher.setUsageLimitPerUser((short) 100);
        voucher.setStartAt(now.minus(7, ChronoUnit.DAYS));
        voucher.setEndAt(now.plus(365, ChronoUnit.DAYS));
        voucher.setIsActive(true);

        voucherRepository.save(voucher);
        log.info("[DEV_SEPAY_VOUCHER] Đã sẵn sàng mã ưu đãi {} (Giảm 127.000đ cho đơn từ 100.000đ).", TEST_VOUCHER_CODE);
    }
}
