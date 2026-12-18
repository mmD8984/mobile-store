package com.mobileshop.backend.service;

import com.mobileshop.backend.exception.AppException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.util.Arrays;

/**
 * Dịch vụ gửi Email OTP (bảo mật tiêu điểm Loyalty cho tài khoản Google - CN 43 Bước 6)
 * và thông báo phát hành Hóa đơn Điện tử VAT (CN 42 Bước 7).
 * - DEV / TEST (MOCK_EMAIL_OTP): Ghi nhận nội bộ trên Console DEV (tuyệt đối chặn trên prod).
 * - PROD (SMTP_EMAIL): Gửi qua máy chủ SMTP chuẩn; báo lỗi rõ ràng nếu thiếu cấu hình SMTP.
 */
@Service
@Slf4j
public class EmailNotificationService {

    private final JavaMailSender mailSender;
    private final Environment environment;

    @Value("${otp.email-provider:MOCK_EMAIL_OTP}")
    private String emailProvider;

    @Value("${spring.mail.host:}")
    private String smtpHost;

    @Value("${spring.mail.username:}")
    private String smtpUsername;

    @Value("${app.mail.from:no-reply@mobilestore.vn}")
    private String fromAddress;

    @Autowired
    public EmailNotificationService(
            @Autowired(required = false) JavaMailSender mailSender,
            Environment environment
    ) {
        this.mailSender = mailSender;
        this.environment = environment;
    }

    public void sendLoyaltyRedeemOtpEmail(String recipientEmail, String otpCode, int pointsToRedeem) {
        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (isProd || "SMTP_EMAIL".equalsIgnoreCase(emailProvider)) {
            if (mailSender == null || smtpHost == null || smtpHost.isBlank()
                    || smtpUsername == null || smtpUsername.isBlank()
                    || smtpUsername.trim().startsWith("<")) {
                throw new AppException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "SMTP_CONFIG_MISSING",
                        "Dịch vụ gửi Email xác thực hiện chưa được cấu hình (SMTP_HOST / SMTP_USERNAME)."
                );
            }
            try {
                SimpleMailMessage msg = new SimpleMailMessage();
                msg.setFrom(fromAddress);
                msg.setTo(recipientEmail.trim());
                msg.setSubject("[MobileStore] Mã OTP xác thực sử dụng điểm thưởng thành viên");
                msg.setText(String.format(
                        "Xin chào,\n\nBạn đang yêu cầu sử dụng %d điểm thưởng thành viên tại MobileStore.\n"
                                + "Mã xác thực OTP 6 chữ số của bạn là: %s\n"
                                + "Thời hạn hiệu lực: 5 phút. Vui lòng không chia sẻ mã này cho bất kỳ ai.\n\nTrân trọng,\nMobileStore",
                        pointsToRedeem, otpCode
                ));
                mailSender.send(msg);
                log.info("[SMTP_EMAIL] Đã gửi mã OTP tiêu điểm Loyalty tới email {}", maskEmail(recipientEmail));
                return;
            } catch (Exception e) {
                log.error("[SMTP_EMAIL] Gửi Email OTP thất bại tới {}: {}",
                        maskEmail(recipientEmail), e.getClass().getSimpleName());
                throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_SEND_FAILED",
                        "Không thể gửi mã xác thực qua Email lúc này. Vui lòng thử lại sau.");
            }
        }

        log.info("==================================================");
        log.info(" [MOCK EMAIL OTP - DEV/TEST MODE]");
        log.info(" Email nhận : {}", recipientEmail);
        log.info(" Mục đích   : Xác thực tiêu {} điểm Loyalty", pointsToRedeem);
        log.info(" MÃ OTP 6 SỐ: {} (Hiệu lực 5 phút)", otpCode);
        log.info("==================================================");
    }

    public boolean sendVatInvoiceEmail(
            String recipientEmail,
            String orderCode,
            String invoiceNumber,
            String taxAuthorityCode,
            String pdfDownloadUrl,
            String xmlDownloadUrl
    ) {
        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        boolean smtpReady = mailSender != null
                && smtpHost != null && !smtpHost.isBlank() && !smtpHost.trim().startsWith("<")
                && smtpUsername != null && !smtpUsername.isBlank() && !smtpUsername.trim().startsWith("<");

        if (smtpReady) {
            try {
                SimpleMailMessage msg = new SimpleMailMessage();
                msg.setFrom(fromAddress);
                msg.setTo(recipientEmail.trim());
                msg.setSubject("[MobileStore] Hóa đơn giá trị gia tăng điện tử - Đơn hàng " + orderCode);
                msg.setText(String.format(
                        "Kính gửi Quý khách / Quý doanh nghiệp,\n\n"
                                + "Hóa đơn điện tử GTGT cho đơn hàng %s đã được ký số phát hành thành công.\n"
                                + "- Số hóa đơn: %s\n"
                                + "- Mã Cơ quan Thuế: %s\n"
                                + "- Tải bản thể hiện PDF: %s\n"
                                + "- Tải dữ liệu gốc XML: %s\n\nTrân trọng,\nMobileStore",
                        orderCode, invoiceNumber, taxAuthorityCode, pdfDownloadUrl, xmlDownloadUrl
                ));
                mailSender.send(msg);
                log.info("[VAT_EMAIL] Đã gửi email hóa đơn điện tử {} tới {}", invoiceNumber, maskEmail(recipientEmail));
                return true;
            } catch (Exception e) {
                log.warn("[VAT_EMAIL] Không gửi được email hóa đơn {} qua SMTP: {}", invoiceNumber, e.getMessage());
                return false;
            }
        }

        if (!isProd) {
            log.info("[VAT_EMAIL DEV] Ghi nhận gửi thông báo hóa đơn điện tử {} (CQT: {}) cho đơn {} tới {}",
                    invoiceNumber, taxAuthorityCode, orderCode, maskEmail(recipientEmail));
            return true;
        }
        return false;
    }

    private static String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return "***";
        }
        int at = email.indexOf('@');
        String prefix = email.substring(0, Math.min(2, at));
        return prefix + "***" + email.substring(at);
    }
}
