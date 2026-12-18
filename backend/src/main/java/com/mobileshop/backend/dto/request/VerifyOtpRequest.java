package com.mobileshop.backend.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class VerifyOtpRequest {

    @Schema(description = "Số điện thoại đã nhận mã OTP", example = "0988777666")
    @NotBlank(message = "Số điện thoại không được để trống")
    @Pattern(regexp = "^(\\+?84|0)[0-9\\s\\-.]{9,14}$", message = "Số điện thoại không hợp lệ")
    private String phoneNumber;

    @Schema(description = "Mã OTP gồm 6 chữ số", example = "123456")
    @NotBlank(message = "Mã OTP không được để trống")
    @Pattern(regexp = "^[0-9]{6}$", message = "Mã OTP phải gồm đúng 6 chữ số")
    private String otpCode;
}
