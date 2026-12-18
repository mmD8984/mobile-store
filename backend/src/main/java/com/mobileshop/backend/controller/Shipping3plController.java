package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.OrderService;
import com.mobileshop.backend.service.Shipping3plService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class Shipping3plController {

    private final Shipping3plService shipping3plService;

    @PostMapping("/api/v1/shipping/calculate-fee")
    public ResponseEntity<ApiResponse<List<Shipping3plService.CarrierQuoteDto>>> calculateFee(
            @RequestBody(required = false) Shipping3plService.CalculateShippingFeeRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(shipping3plService.calculateQuotes(req)));
    }

    @PostMapping("/api/v1/orders/manage/{orderId}/push-3pl")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<OrderService.OrderDetailDto>> pushOrderTo3pl(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId,
            @Valid @RequestBody Shipping3plService.Push3plOrderRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã tạo vận đơn điện tử 3PL thành công.",
                shipping3plService.pushOrderTo3plCarrier(currentUser, orderId, req)
        ));
    }

    @GetMapping(value = "/api/v1/shipments/{shipmentId}/label", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<byte[]> printShippingLabel(@PathVariable Long shipmentId) {
        String html = shipping3plService.renderPrintableA6ShippingLabelHtml(shipmentId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/html; charset=UTF-8")
                .body(html.getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/api/v1/webhooks/3pl/{carrier}")
    public ResponseEntity<Shipping3plService.WebhookAckDto> handle3plWebhook(
            @PathVariable String carrier,
            @RequestHeader(value = "X-Webhook-Secret", required = false) String webhookSecret,
            @RequestBody Map<String, Object> payload
    ) {
        return ResponseEntity.ok(shipping3plService.handleCarrierWebhook(carrier, webhookSecret, payload));
    }
}
