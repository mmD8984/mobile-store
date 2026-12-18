package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.*;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.*;
import com.mobileshop.backend.security.StoreScopeGuard;
import com.mobileshop.backend.util.OtpProviderUtils;
import com.mobileshop.backend.util.TextFormatUtils;
import jakarta.validation.constraints.*;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;

/**
 * CN 43: Tích điểm Thành viên & Hạng Thẻ VIP Loyalty.
 * - Quy đổi cố định: 1 điểm = 1.000 VNĐ (LOYALTY_POINT_VALUE_VND).
 * - Tích điểm mặc định: 1% giá trị thanh toán thực tế khi đơn COMPLETED & PAID.
 * - Mốc hạng thẻ mặc định: Chuẩn (<10tr), Bạc (>=10tr), Vàng (>=30tr), Kim Cương (>=50tr).
 * - Bảo mật tiêu điểm: Khi dùng từ >= 50 điểm (50.000đ) trở lên, bắt buộc gửi và xác thực
 *   mã OTP 6 chữ số (gửi SMS cho tài khoản SĐT hoặc Email cho tài khoản Google).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LoyaltyService {

    private final UserRepository userRepository;
    private final LoyaltyTierRepository loyaltyTierRepository;
    private final LoyaltyPointTransactionRepository loyaltyTxRepository;
    private final OtpRequestRepository otpRequestRepository;
    private final List<OtpProvider> otpProviders;
    private final EmailNotificationService emailNotificationService;
    private final SystemConfigService systemConfigService;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;
    private final StoreScopeGuard storeScopeGuard;

    @Value("${otp.login-provider:}")
    private String configuredLoginOtpProvider;

    @Value("${otp.expiry-minutes:5}")
    private int otpExpiryMinutes;

    @Value("${otp.max-attempts:5}")
    private int otpMaxAttempts;

    private final SecureRandom secureRandom = new SecureRandom();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LoyaltySummaryDto {
        private Long userId;
        private String accountType;
        private Integer currentPoints;
        private BigDecimal pointValueVnd;
        private Integer otpThresholdPoints;
        private BigDecimal annualSpend;
        private BigDecimal lifetimeSpend;
        private LoyaltyTier currentTier;
        private LoyaltyTier nextTier;
        private BigDecimal amountToNextTier;
        private List<LoyaltyTier> allTiers;
        private List<LoyaltyPointTransaction> recentTransactions;
    }

    @Data
    public static class SendRedeemOtpRequest {
        @Min(value = 1, message = "Số điểm cần tiêu phải lớn hơn 0")
        private int pointsToRedeem;

        // Cho phép nhân viên POS yêu cầu gửi OTP tới khách hàng thành viên tại quầy
        private Long targetCustomerId;
    }

    @Data
    public static class UpdateLoyaltyTierRequest {
        @NotBlank(message = "Tên hạng thẻ không được để trống")
        private String name;

        @NotNull
        @DecimalMin("0.0")
        private BigDecimal minAnnualSpend;

        @NotNull
        @DecimalMin("0.0")
        private BigDecimal earnRatePercent;

        @NotNull
        @DecimalMin("0.0")
        private BigDecimal tierDiscountPercent;

        private String benefitsDescription;
        private Boolean isActive = true;
    }

    public record RedeemResult(int redeemedPoints, BigDecimal discountAmount, boolean otpVerified) {}

    // =========================================================================
    // CUSTOMER & POS LOYALTY QUERIES + OTP SENDING
    // =========================================================================

    @Transactional(readOnly = true)
    public LoyaltySummaryDto getMyLoyaltySummary(User currentUser) {
        storeScopeGuard.requireAuthenticated(currentUser);
        User freshUser = userRepository.findById(currentUser.getId())
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản."));
        return buildSummaryForUser(freshUser);
    }

    @Transactional(readOnly = true)
    public LoyaltySummaryDto buildSummaryForUser(User user) {
        List<LoyaltyTier> tiers = loyaltyTierRepository.findByIsActiveTrueOrderByMinAnnualSpendAscDisplayOrderAsc();
        LoyaltyTier currentTier = resolveTierForSpend(tiers, user.getAnnualSpend(), user.getLoyaltyTierId());
        LoyaltyTier nextTier = null;
        for (LoyaltyTier t : tiers) {
            if (t.getMinAnnualSpend().compareTo(user.getAnnualSpend()) > 0) {
                nextTier = t;
                break;
            }
        }
        BigDecimal toNext = nextTier != null
                ? nextTier.getMinAnnualSpend().subtract(user.getAnnualSpend()).max(BigDecimal.ZERO)
                : BigDecimal.ZERO;

        BigDecimal pointValue = systemConfigService.getDecimal("LOYALTY_POINT_VALUE_VND", new BigDecimal("1000"));
        int otpThreshold = systemConfigService.getInt("LOYALTY_OTP_THRESHOLD_POINTS", 50);
        String accountType = (user.getGoogleSub() != null && !user.getGoogleSub().isBlank())
                || (user.getPhoneNumber() == null || user.getPhoneNumber().isBlank())
                ? "GOOGLE"
                : "PHONE";

        return LoyaltySummaryDto.builder()
                .userId(user.getId())
                .accountType(accountType)
                .currentPoints(user.getLoyaltyPoints())
                .pointValueVnd(pointValue)
                .otpThresholdPoints(otpThreshold)
                .annualSpend(user.getAnnualSpend())
                .lifetimeSpend(user.getLifetimeSpend())
                .currentTier(currentTier)
                .nextTier(nextTier)
                .amountToNextTier(toNext)
                .allTiers(tiers)
                .recentTransactions(loyaltyTxRepository.findByUserIdOrderByCreatedAtDescIdDesc(user.getId()))
                .build();
    }

    @Transactional
    public Map<String, Object> sendRedeemPointsOtp(User actor, SendRedeemOtpRequest req, String ipAddress) {
        storeScopeGuard.requireAuthenticated(actor);
        User targetUser;
        if (actor.getRole() == Role.CUSTOMER) {
            targetUser = userRepository.findById(actor.getId())
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản."));
        } else {
            if (req.getTargetCustomerId() == null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "TARGET_CUSTOMER_REQUIRED",
                        "Vui lòng chọn khách hàng thành viên cần gửi mã xác thực tiêu điểm tại quầy.");
            }
            targetUser = userRepository.findById(req.getTargetCustomerId())
                    .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy khách hàng thành viên."));
        }

        if (req.getPointsToRedeem() > targetUser.getLoyaltyPoints()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INSUFFICIENT_LOYALTY_POINTS",
                    "Số điểm yêu cầu (" + req.getPointsToRedeem() + ") vượt quá số dư điểm hiện có (" + targetUser.getLoyaltyPoints() + " điểm).");
        }

        String otpCode = String.format("%06d", secureRandom.nextInt(1_000_000));
        Instant now = Instant.now();

        boolean isPhoneAccount = targetUser.getPhoneNumber() != null && !targetUser.getPhoneNumber().isBlank();
        String channel;
        String maskedTarget;
        boolean externalOrRealDelivery = false;

        if (isPhoneAccount) {
            OtpProvider smsProvider = resolveSmsProvider();
            boolean externalVerification = smsProvider.usesExternalVerification();
            String otpHash;
            if (externalVerification) {
                smsProvider.dispatchOtp(targetUser.getPhoneNumber(), otpCode, "SMS");
                otpHash = OtpProviderUtils.EXTERNAL_OTP_HASH_PREFIX
                        + smsProvider.getProviderCode() + ":" + UUID.randomUUID();
                externalOrRealDelivery = true;
            } else {
                String effectiveOtp = smsProvider.dispatchOtp(targetUser.getPhoneNumber(), otpCode, "SMS");
                otpHash = passwordEncoder.encode(effectiveOtp);
            }
            otpRequestRepository.save(OtpRequest.builder()
                    .phoneNumber(targetUser.getPhoneNumber())
                    .email(null)
                    .purpose(OtpPurpose.REDEEM_LOYALTY_POINTS)
                    .otpHash(otpHash)
                    .provider(smsProvider.getProviderCode())
                    .ipAddress(ipAddress)
                    .turnstileVerified(true)
                    .attemptCount((short) 0)
                    .maxAttempts((short) otpMaxAttempts)
                    .isUsed(false)
                    .expiresAt(now.plusSeconds((long) otpExpiryMinutes * 60))
                    .build());
            channel = "SMS";
            maskedTarget = TextFormatUtils.maskPhone(targetUser.getPhoneNumber());
        } else if (targetUser.getEmail() != null && !targetUser.getEmail().isBlank()) {
            String mode = OtpProviderUtils.resolveValidatedMode(configuredLoginOtpProvider, environment);
            boolean sentViaSmtp = OtpProviderUtils.MODE_TWILIO_VERIFY.equals(mode)
                    && emailNotificationService.isSmtpConfigured();
            emailNotificationService.sendLoyaltyRedeemOtpEmail(targetUser.getEmail(), otpCode, req.getPointsToRedeem());
            otpRequestRepository.save(OtpRequest.builder()
                    .phoneNumber(null)
                    .email(targetUser.getEmail().trim().toLowerCase(Locale.ROOT))
                    .purpose(OtpPurpose.REDEEM_LOYALTY_POINTS)
                    .otpHash(passwordEncoder.encode(otpCode))
                    .provider(sentViaSmtp ? "SMTP_EMAIL" : OtpProviderUtils.MODE_DEV)
                    .ipAddress(ipAddress)
                    .turnstileVerified(true)
                    .attemptCount((short) 0)
                    .maxAttempts((short) otpMaxAttempts)
                    .isUsed(false)
                    .expiresAt(now.plusSeconds((long) otpExpiryMinutes * 60))
                    .build());
            externalOrRealDelivery = sentViaSmtp;
            channel = "EMAIL";
            maskedTarget = TextFormatUtils.maskEmail(targetUser.getEmail());
        } else {
            throw new AppException(HttpStatus.BAD_REQUEST, "NO_VERIFICATION_CHANNEL",
                    "Tài khoản không có Số điện thoại hoặc Email xác thực để nhận mã OTP tiêu điểm.");
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("channel", channel);
        result.put("maskedDestination", maskedTarget);
        result.put("expiresInSeconds", otpExpiryMinutes * 60);
        // CHỈ hiển thị mã thử nghiệm trong môi trường DEV/TEST khi bật sandbox và không gửi qua TWILIO_VERIFY/SMTP
        if (!OtpProviderUtils.isProdProfile(environment)
                && Boolean.parseBoolean(environment.getProperty("app.sandbox-enabled", "true"))
                && !externalOrRealDelivery) {
            result.put("devOtpCode", otpCode);
        }
        return result;
    }

    // =========================================================================
    // TRANSACTIONAL ORDER & POS HOOKS (PESSIMISTIC LOCK)
    // =========================================================================

    @Transactional(readOnly = true)
    public BigDecimal calculateTierDiscountAmount(User user, BigDecimal baseSubtotal) {
        if (user == null || baseSubtotal == null || baseSubtotal.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        List<LoyaltyTier> tiers = loyaltyTierRepository.findByIsActiveTrueOrderByMinAnnualSpendAscDisplayOrderAsc();
        LoyaltyTier tier = resolveTierForSpend(tiers, user.getAnnualSpend(), user.getLoyaltyTierId());
        if (tier == null || tier.getTierDiscountPercent() == null || tier.getTierDiscountPercent().compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        return baseSubtotal.multiply(tier.getTierDiscountPercent())
                .divide(new BigDecimal("100"), 0, RoundingMode.HALF_UP)
                .setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * CN 43 Bước 5-6: Trừ điểm thưởng dưới khóa dòng Pessimistic Lock trên User.
     * Bắt buộc xác thực OTP 6 chữ số nếu số điểm tiêu >= LOYALTY_OTP_THRESHOLD_POINTS (mặc định 50 điểm = 50.000đ).
     */
    @Transactional(noRollbackFor = AppException.class)
    public RedeemResult redeemPointsForOrder(
            Long userId,
            int requestedPoints,
            String otpCode,
            BigDecimal maxRedeemablePayableAmount
    ) {
        if (userId == null || requestedPoints <= 0) {
            return new RedeemResult(0, BigDecimal.ZERO, false);
        }

        User lockedUser = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản thành viên."));

        if (requestedPoints > lockedUser.getLoyaltyPoints()) {
            throw new AppException(HttpStatus.CONFLICT, "INSUFFICIENT_LOYALTY_POINTS",
                    "Số điểm tích lũy hiện tại (" + lockedUser.getLoyaltyPoints() + " điểm) không đủ để trừ " + requestedPoints + " điểm.");
        }

        int otpThreshold = systemConfigService.getInt("LOYALTY_OTP_THRESHOLD_POINTS", 50);
        boolean otpVerified = false;
        if (requestedPoints >= otpThreshold) {
            if (otpCode == null || !otpCode.trim().matches("^[0-9]{6}$")) {
                throw new AppException(HttpStatus.BAD_REQUEST, "LOYALTY_OTP_REQUIRED",
                        "Giao dịch sử dụng từ " + otpThreshold + " điểm trở lên bắt buộc nhập mã xác thực OTP 6 chữ số.");
            }
            verifyRedeemOtpInternal(lockedUser, otpCode.trim());
            otpVerified = true;
        }

        BigDecimal pointValueVnd = systemConfigService.getDecimal("LOYALTY_POINT_VALUE_VND", new BigDecimal("1000"));
        BigDecimal requestedDiscount = pointValueVnd.multiply(BigDecimal.valueOf(requestedPoints)).setScale(2, RoundingMode.HALF_UP);
        int effectivePoints = requestedPoints;
        BigDecimal effectiveDiscount = requestedDiscount;

        if (maxRedeemablePayableAmount != null && effectiveDiscount.compareTo(maxRedeemablePayableAmount) > 0) {
            effectivePoints = maxRedeemablePayableAmount.divide(pointValueVnd, 0, RoundingMode.FLOOR).intValue();
            if (effectivePoints <= 0) {
                return new RedeemResult(0, BigDecimal.ZERO, otpVerified);
            }
            effectiveDiscount = pointValueVnd.multiply(BigDecimal.valueOf(effectivePoints)).setScale(2, RoundingMode.HALF_UP);
        }

        int nextBalance = lockedUser.getLoyaltyPoints() - effectivePoints;
        lockedUser.setLoyaltyPoints(nextBalance);
        userRepository.save(lockedUser);

        return new RedeemResult(effectivePoints, effectiveDiscount, otpVerified);
    }

    @Transactional
    public void recordRedeemTransaction(Long userId, Long orderId, String orderCode, int redeemedPoints, boolean otpVerified) {
        if (userId == null || redeemedPoints <= 0) return;
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) return;
        loyaltyTxRepository.save(LoyaltyPointTransaction.builder()
                .userId(userId)
                .orderId(orderId)
                .transactionType("REDEEM")
                .pointsDelta(-redeemedPoints)
                .balanceAfter(user.getLoyaltyPoints())
                .otpVerified(otpVerified)
                .description("Sử dụng " + redeemedPoints + " điểm thanh toán đơn hàng " + orderCode)
                .build());
    }

    /**
     * Hoàn trả lại điểm đã trừ nếu đơn hàng bị hủy (Idempotent chống hoàn điểm 2 lần).
     */
    @Transactional
    public void refundRedeemedPointsOnOrderCancel(Order cancelledOrder) {
        if (cancelledOrder.getUserId() == null
                || cancelledOrder.getLoyaltyPointsRedeemed() == null
                || cancelledOrder.getLoyaltyPointsRedeemed() <= 0) {
            return;
        }
        if (loyaltyTxRepository.existsByOrderIdAndTransactionType(cancelledOrder.getId(), "REFUND_REDEEM")) {
            return;
        }

        User lockedUser = userRepository.findByIdForUpdate(cancelledOrder.getUserId()).orElse(null);
        if (lockedUser == null) return;

        int pts = cancelledOrder.getLoyaltyPointsRedeemed();
        int nextBalance = lockedUser.getLoyaltyPoints() + pts;
        lockedUser.setLoyaltyPoints(nextBalance);
        userRepository.save(lockedUser);

        loyaltyTxRepository.save(LoyaltyPointTransaction.builder()
                .userId(lockedUser.getId())
                .orderId(cancelledOrder.getId())
                .transactionType("REFUND_REDEEM")
                .pointsDelta(pts)
                .balanceAfter(nextBalance)
                .otpVerified(false)
                .description("Hoàn trả " + pts + " điểm do hủy đơn hàng " + cancelledOrder.getOrderCode())
                .build());
    }

    /**
     * CN 43 Bước 2-3: Cộng điểm thưởng (mặc định 1% hoặc theo hạng thẻ) & tự động xét nâng hạng thẻ VIP
     * khi đơn hàng đạt COMPLETED & PAID (Idempotent: chỉ cộng đúng 1 lần trên mỗi order_id, bỏ qua Split Parent).
     */
    @Transactional
    public int awardPointsAndRefreshTierOnOrderCompleted(Order completedOrder) {
        if (completedOrder.getUserId() == null || Boolean.TRUE.equals(completedOrder.getIsSplitParent())) {
            return 0;
        }
        if (!"COMPLETED".equals(completedOrder.getOrderStatus()) || !"PAID".equals(completedOrder.getPaymentStatus())) {
            return 0;
        }
        if (loyaltyTxRepository.existsByOrderIdAndTransactionType(completedOrder.getId(), "EARN")) {
            return completedOrder.getLoyaltyPointsEarned() != null ? completedOrder.getLoyaltyPointsEarned() : 0;
        }

        User lockedUser = userRepository.findByIdForUpdate(completedOrder.getUserId()).orElse(null);
        if (lockedUser == null) return 0;

        BigDecimal netPaid = completedOrder.getTotalAmount()
                .subtract(completedOrder.getRefundedAmount() != null ? completedOrder.getRefundedAmount() : BigDecimal.ZERO)
                .max(BigDecimal.ZERO);

        // Cập nhật tổng chi tiêu & nâng hạng thẻ thành viên
        lockedUser.setCompletedOrdersCount(lockedUser.getCompletedOrdersCount() + 1);
        lockedUser.setLifetimeSpend(lockedUser.getLifetimeSpend().add(netPaid));
        lockedUser.setAnnualSpend(lockedUser.getAnnualSpend().add(netPaid));

        List<LoyaltyTier> tiers = loyaltyTierRepository.findByIsActiveTrueOrderByMinAnnualSpendAscDisplayOrderAsc();
        LoyaltyTier currentTier = resolveTierForSpend(tiers, lockedUser.getAnnualSpend(), lockedUser.getLoyaltyTierId());
        if (currentTier != null) {
            lockedUser.setLoyaltyTierId(currentTier.getId());
        }

        BigDecimal defaultRatePct = systemConfigService.getDecimal("LOYALTY_DEFAULT_EARN_RATE_PERCENT", new BigDecimal("1.00"));
        BigDecimal effectiveRatePct = (currentTier != null && currentTier.getEarnRatePercent() != null
                && currentTier.getEarnRatePercent().compareTo(defaultRatePct) > 0)
                ? currentTier.getEarnRatePercent()
                : defaultRatePct;

        BigDecimal pointValueVnd = systemConfigService.getDecimal("LOYALTY_POINT_VALUE_VND", new BigDecimal("1000"));
        BigDecimal rewardVnd = netPaid.multiply(effectiveRatePct).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        int earnedPoints = pointValueVnd.compareTo(BigDecimal.ZERO) > 0
                ? rewardVnd.divide(pointValueVnd, 0, RoundingMode.FLOOR).intValue()
                : 0;

        if (earnedPoints > 0) {
            int nextBalance = lockedUser.getLoyaltyPoints() + earnedPoints;
            lockedUser.setLoyaltyPoints(nextBalance);
            loyaltyTxRepository.save(LoyaltyPointTransaction.builder()
                    .userId(lockedUser.getId())
                    .orderId(completedOrder.getId())
                    .transactionType("EARN")
                    .pointsDelta(earnedPoints)
                    .balanceAfter(nextBalance)
                    .otpVerified(false)
                    .description("Tích điểm thưởng (" + effectiveRatePct.stripTrailingZeros().toPlainString()
                            + "%) từ đơn hoàn tất " + completedOrder.getOrderCode())
                    .build());
        }

        userRepository.save(lockedUser);
        return earnedPoints;
    }

    /**
     * Thu hồi tương ứng điểm đã cộng & giảm tổng chi tiêu khi hoàn tiền một phần / toàn phần sau COMPLETED (RMA - CN 39).
     */
    @Transactional
    public void revokeProportionalEarnedPointsOnCompletedOrderRefund(Order order, BigDecimal newlyRefundedDelta) {
        if (order.getUserId() == null || newlyRefundedDelta == null || newlyRefundedDelta.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        User lockedUser = userRepository.findByIdForUpdate(order.getUserId()).orElse(null);
        if (lockedUser == null) return;

        lockedUser.setLifetimeSpend(lockedUser.getLifetimeSpend().subtract(newlyRefundedDelta).max(BigDecimal.ZERO));
        lockedUser.setAnnualSpend(lockedUser.getAnnualSpend().subtract(newlyRefundedDelta).max(BigDecimal.ZERO));

        List<LoyaltyTier> tiers = loyaltyTierRepository.findByIsActiveTrueOrderByMinAnnualSpendAscDisplayOrderAsc();
        LoyaltyTier updatedTier = resolveTierForSpend(tiers, lockedUser.getAnnualSpend(), lockedUser.getLoyaltyTierId());
        if (updatedTier != null) {
            lockedUser.setLoyaltyTierId(updatedTier.getId());
        }

        if (order.getLoyaltyPointsEarned() != null && order.getLoyaltyPointsEarned() > 0
                && order.getTotalAmount().compareTo(BigDecimal.ZERO) > 0) {
            int pointsToRevoke = BigDecimal.valueOf(order.getLoyaltyPointsEarned())
                    .multiply(newlyRefundedDelta)
                    .divide(order.getTotalAmount(), 0, RoundingMode.HALF_UP)
                    .intValue();
            int actualRevoked = Math.min(pointsToRevoke, lockedUser.getLoyaltyPoints());
            if (actualRevoked > 0) {
                int nextBal = lockedUser.getLoyaltyPoints() - actualRevoked;
                lockedUser.setLoyaltyPoints(nextBal);
                loyaltyTxRepository.save(LoyaltyPointTransaction.builder()
                        .userId(lockedUser.getId())
                        .orderId(order.getId())
                        .transactionType("REVOKE_EARN")
                        .pointsDelta(-actualRevoked)
                        .balanceAfter(nextBal)
                        .otpVerified(false)
                        .description("Thu hồi " + actualRevoked + " điểm thưởng tương ứng phần hoàn tiền đơn " + order.getOrderCode())
                        .build());
            }
        }
        userRepository.save(lockedUser);
    }

    // =========================================================================
    // ADMIN MANAGEMENT (CN 43)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<LoyaltyTier> getAllTiersAdmin(User admin) {
        storeScopeGuard.requireAdmin(admin);
        return loyaltyTierRepository.findAllByOrderByDisplayOrderAscIdAsc();
    }

    @Transactional
    public LoyaltyTier updateTierAdmin(User admin, Short tierId, UpdateLoyaltyTierRequest req) {
        storeScopeGuard.requireAdmin(admin);
        LoyaltyTier tier = loyaltyTierRepository.findById(tierId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy hạng thẻ #" + tierId));
        tier.setName(req.getName().trim());
        tier.setMinAnnualSpend(req.getMinAnnualSpend());
        tier.setEarnRatePercent(req.getEarnRatePercent());
        tier.setTierDiscountPercent(req.getTierDiscountPercent());
        tier.setBenefitsDescription(req.getBenefitsDescription());
        if (req.getIsActive() != null) {
            tier.setIsActive(req.getIsActive());
        }
        return loyaltyTierRepository.save(tier);
    }

    // =========================================================================
    // INTERNAL HELPERS
    // =========================================================================

    private void verifyRedeemOtpInternal(User user, String otpCode) {
        Instant now = Instant.now();
        Optional<OtpRequest> otpOpt;
        if (user.getPhoneNumber() != null && !user.getPhoneNumber().isBlank()) {
            otpOpt = otpRequestRepository.findTopByPhoneNumberAndPurposeAndIsUsedFalseOrderByCreatedAtDesc(
                    user.getPhoneNumber(), OtpPurpose.REDEEM_LOYALTY_POINTS);
        } else if (user.getEmail() != null && !user.getEmail().isBlank()) {
            otpOpt = otpRequestRepository.findTopByEmailAndPurposeAndIsUsedFalseOrderByCreatedAtDesc(
                    user.getEmail().trim().toLowerCase(Locale.ROOT), OtpPurpose.REDEEM_LOYALTY_POINTS);
        } else {
            otpOpt = Optional.empty();
        }

        OtpRequest otp = otpOpt.orElseThrow(() -> new AppException(HttpStatus.BAD_REQUEST, "LOYALTY_OTP_NOT_FOUND",
                "Chưa có mã OTP xác thực tiêu điểm hợp lệ. Vui lòng nhấn nhận mã OTP trước."));

        if (now.isAfter(otp.getExpiresAt())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "LOYALTY_OTP_EXPIRED",
                    "Mã OTP xác thực tiêu điểm đã hết hạn (quá 5 phút). Vui lòng lấy mã mới.");
        }
        if (otp.getAttemptCount() >= otp.getMaxAttempts()) {
            throw new AppException(HttpStatus.TOO_MANY_REQUESTS, "LOYALTY_OTP_LOCKED",
                    "Mã OTP tiêu điểm đã bị khóa do nhập sai quá số lần quy định.");
        }
        String storedOtpHash = otp.getOtpHash();
        boolean matched;
        if (storedOtpHash != null && storedOtpHash.startsWith(OtpProviderUtils.EXTERNAL_OTP_HASH_PREFIX)) {
            String remainder = storedOtpHash.substring(OtpProviderUtils.EXTERNAL_OTP_HASH_PREFIX.length());
            int sepIdx = remainder.indexOf(':');
            String extProviderCode = sepIdx > 0 ? remainder.substring(0, sepIdx) : remainder;
            OtpProvider externalProvider = OtpProviderUtils.resolveExternalProviderByCode(otpProviders, extProviderCode);
            matched = externalProvider.verifyExternalOtp(user.getPhoneNumber(), otpCode);
        } else {
            matched = passwordEncoder.matches(otpCode, storedOtpHash);
        }

        if (!matched) {
            short newAttempts = (short) (otp.getAttemptCount() + 1);
            otp.setAttemptCount(newAttempts);
            otpRequestRepository.save(otp);
            if (newAttempts >= otp.getMaxAttempts()) {
                throw new AppException(HttpStatus.TOO_MANY_REQUESTS, "LOYALTY_OTP_LOCKED",
                        "Mã OTP tiêu điểm đã bị khóa do nhập sai quá số lần quy định.");
            }
            throw new AppException(HttpStatus.BAD_REQUEST, "LOYALTY_OTP_INVALID",
                    "Mã OTP xác thực tiêu điểm không chính xác.");
        }

        otp.setAttemptCount((short) (otp.getAttemptCount() + 1));
        otp.setIsUsed(true);
        otp.setVerifiedAt(now);
        otpRequestRepository.save(otp);
    }

    private LoyaltyTier resolveTierForSpend(List<LoyaltyTier> sortedAscTiers, BigDecimal spend, Short currentTierId) {
        if (sortedAscTiers == null || sortedAscTiers.isEmpty()) {
            return null;
        }
        BigDecimal safeSpend = spend != null ? spend : BigDecimal.ZERO;
        LoyaltyTier matched = sortedAscTiers.get(0);
        for (LoyaltyTier t : sortedAscTiers) {
            if (safeSpend.compareTo(t.getMinAnnualSpend()) >= 0) {
                matched = t;
            }
        }
        if (currentTierId != null) {
            for (LoyaltyTier t : sortedAscTiers) {
                if (t.getId().equals(currentTierId) && t.getMinAnnualSpend().compareTo(matched.getMinAnnualSpend()) > 0) {
                    matched = t;
                }
            }
        }
        return matched;
    }

    private OtpProvider resolveSmsProvider() {
        return OtpProviderUtils.resolveSmsProvider(otpProviders, environment, configuredLoginOtpProvider);
    }
}
