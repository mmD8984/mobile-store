package com.mobileshop.backend.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class GoogleLoginRequest {

    @Schema(
        description = "Google ID Token (JWT) do Google Identity Services cấp sau khi xác thực tài khoản Google",
        example = "eyJhbGciOiJSUzI1NiIsImtpZCI6Ij..."
    )
    @NotBlank(message = "Google ID Token không được để trống")
    private String idToken;
}
