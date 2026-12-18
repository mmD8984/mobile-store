package com.mobileshop.backend.config;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Value("${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000}")
    private String allowedOrigins;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((request, response, authException) -> {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.getWriter().write(String.format(
                            "{\"status\":401,\"code\":\"UNAUTHORIZED\",\"message\":\"Vui lòng đăng nhập hoặc cung cấp JWT Token hợp lệ.\",\"timestamp\":\"%s\"}",
                            LocalDateTime.now()
                    ));
                })
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.getWriter().write(String.format(
                            "{\"status\":403,\"code\":\"FORBIDDEN\",\"message\":\"Bạn không có quyền truy cập tài nguyên này.\",\"timestamp\":\"%s\"}",
                            LocalDateTime.now()
                    ));
                })
            )
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/api/v1/auth/send-otp",
                    "/api/v1/auth/verify-otp",
                    "/api/v1/auth/google",
                    "/api/v1/auth/turnstile-config",
                    "/uploads/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html",
                    "/v3/api-docs/**"
                ).permitAll()
                .requestMatchers(HttpMethod.GET,
                    "/api/v1/products/**",
                    "/api/v1/categories/**",
                    "/api/v1/brands/**",
                    "/api/v1/device-models/**",
                    "/api/v1/promotions/**",
                    "/api/v1/reviews/product/**",
                    "/api/v1/stores/**",
                    "/api/v1/inventories/**",
                    "/api/v1/warranty/**",
                    "/api/v1/geocoding/**",
                    "/api/v1/vat/lookup-tax-code/**",
                    "/api/v1/vat/invoices/*/pdf",
                    "/api/v1/vat/invoices/*/xml",
                    "/api/v1/shipments/*/label",
                    "/api/v1/transfers/*/print",
                    "/api/v1/rma/*/print"
                ).permitAll()
                .requestMatchers(HttpMethod.POST,
                    "/api/v1/payments/webhook/sepay",
                    "/api/v1/webhooks/3pl/**",
                    "/api/v1/shipping/calculate-fee"
                ).permitAll()
                // Phân quyền chặt chẽ theo 3 vai trò cố định: CUSTOMER, STAFF, ADMIN
                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/v1/pos/**").hasRole("STAFF")
                .requestMatchers(
                    "/api/v1/orders/manage/**",
                    "/api/v1/inventory/**",
                    "/api/v1/goods-receipts/**",
                    "/api/v1/suppliers/**",
                    "/api/v1/transfers/**",
                    "/api/v1/rma/**"
                ).hasAnyRole("STAFF", "ADMIN")
                .requestMatchers(
                    "/api/v1/cart/**",
                    "/api/v1/profile/**",
                    "/api/v1/loyalty/**",
                    "/api/v1/orders/checkout",
                    "/api/v1/orders/evaluate-fulfillment",
                    "/api/v1/orders/my-orders/**",
                    "/api/v1/promotions/vouchers/preview",
                    "/api/v1/reviews/eligible-items",
                    "/api/v1/reviews/upload-media",
                    "/api/v1/reviews/my-reviews"
                ).hasRole("CUSTOMER")
                .requestMatchers(HttpMethod.POST, "/api/v1/reviews").hasRole("CUSTOMER")
                .requestMatchers(HttpMethod.PUT, "/api/v1/reviews/*").hasRole("CUSTOMER")
                .requestMatchers(HttpMethod.DELETE, "/api/v1/reviews/*").hasRole("CUSTOMER")
                .anyRequest().authenticated()
            )
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of("Authorization", "Content-Disposition"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
