package com.mobileshop.backend.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SendOtpRequest {

    @Schema(description = "Số điện thoại di động Việt Nam (10 chữ số, chấp nhận 0xxxxxxxxx hoặc +84xxxxxxxxx)", example = "0988777666")
    @NotBlank(message = "Số điện thoại không được để trống")
    @Pattern(regexp = "^(\\+?84|0)[0-9\\s\\-.]{9,14}$", message = "Số điện thoại không hợp lệ (ví dụ 09xxxxxxxx hoặc +849xxxxxxxx)")
    private String phoneNumber;

    @Schema(description = "Token xác minh người thật từ Cloudflare Turnstile (CN 44)")
    @Size(max = 2048, message = "Token Turnstile không hợp lệ")
    private String turnstileToken;

    @Schema(description = "Định danh thiết bị để giới hạn tối đa 5 OTP/ngày trên cùng thiết bị/IP (CN 44)")
    @Size(max = 150, message = "Mã định danh thiết bị tối đa 150 ký tự")
    private String deviceFingerprint;
}
