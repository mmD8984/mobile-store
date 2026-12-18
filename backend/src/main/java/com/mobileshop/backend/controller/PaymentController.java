package com.mobileshop.backend.controller;

import com.mobileshop.backend.service.SepayWebhookService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final SepayWebhookService sepayWebhookService;

    @PostMapping("/webhook/sepay")
    public ResponseEntity<SepayWebhookService.SepayWebhookResponse> receiveSepayWebhook(
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader,
            @RequestBody(required = false) Map<String, Object> payload
    ) {
        return ResponseEntity.ok(sepayWebhookService.processWebhook(authorizationHeader, payload));
    }
}
