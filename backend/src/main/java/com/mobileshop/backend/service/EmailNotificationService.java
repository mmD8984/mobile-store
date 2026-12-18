package com.mobileshop.backend.service;

import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.util.OtpProviderUtils;
import com.mobileshop.backend.util.TextFormatUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * Dịch vụ gửi Email OTP (bảo mật tiêu điểm Loyalty cho tài khoản Google - CN 43 Bước 6)
 * và thông báo phát hành Hóa đơn Điện tử VAT (CN 42 Bước 7).
 * - dev_mode: Ghi nhận nội bộ trên Console DEV/TEST (tuyệt đối chặn trên prod).
 * - TWILIO_VERIFY: Gửi qua máy chủ SMTP chuẩn nếu đã cấu hình; trên prod bắt buộc phải cấu hình SMTP.
 */
@Service
@Slf4j
public class EmailNotificationService {

    private final JavaMailSender mailSender;
    private final Environment environment;

    @Value("${otp.login-provider:}")
    private String loginOtpProvider = "";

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

    public boolean isSmtpConfigured() {
        return mailSender != null
                && smtpHost != null && !smtpHost.isBlank() && !smtpHost.trim().startsWith("<")
                && smtpUsername != null && !smtpUsername.isBlank() && !smtpUsername.trim().startsWith("<");
    }

    public void sendLoyaltyRedeemOtpEmail(String recipientEmail, String otpCode, int pointsToRedeem) {
        String mode = OtpProviderUtils.resolveValidatedMode(loginOtpProvider, environment);
        boolean isProd = OtpProviderUtils.isProdProfile(environment);
        if (OtpProviderUtils.MODE_TWILIO_VERIFY.equals(mode)) {
            if (isSmtpConfigured()) {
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
                    log.info("[SMTP_EMAIL] Đã gửi mã OTP tiêu điểm Loyalty tới email {}", TextFormatUtils.maskEmail(recipientEmail));
                    return;
                } catch (Exception e) {
                    log.error("[SMTP_EMAIL] Gửi Email OTP thất bại tới {}: {}",
                            TextFormatUtils.maskEmail(recipientEmail), e.getClass().getSimpleName());
                    throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_SEND_FAILED",
                            "Không thể gửi mã xác thực qua Email lúc này. Vui lòng thử lại sau.");
                }
            }
            if (isProd) {
                throw new AppException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "SMTP_CONFIG_MISSING",
                        "Dịch vụ gửi Email xác thực hiện chưa được cấu hình (SMTP_HOST / SMTP_USERNAME)."
                );
            }
        }

        log.info("==================================================");
        log.info(" [DEV MODE EMAIL OTP]");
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
        boolean isProd = OtpProviderUtils.isProdProfile(environment);
        boolean smtpReady = isSmtpConfigured();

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
                log.info("[VAT_EMAIL] Đã gửi email hóa đơn điện tử {} tới {}", invoiceNumber, TextFormatUtils.maskEmail(recipientEmail));
                return true;
            } catch (Exception e) {
                log.warn("[VAT_EMAIL] Không gửi được email hóa đơn {} qua SMTP: {}", invoiceNumber, e.getMessage());
                return false;
            }
        }

        if (!isProd) {
            log.info("[VAT_EMAIL DEV] Ghi nhận gửi thông báo hóa đơn điện tử {} (CQT: {}) cho đơn {} tới {}",
                    invoiceNumber, taxAuthorityCode, orderCode, TextFormatUtils.maskEmail(recipientEmail));
            return true;
        }
        return false;
    }
}
