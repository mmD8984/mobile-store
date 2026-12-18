package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.RmaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/v1/rma")
@RequiredArgsConstructor
public class RmaController {

    private final RmaService rmaService;

    @GetMapping("/lookup-imei/{imei}")
    public ResponseEntity<ApiResponse<RmaService.ImeiRmaLookupDto>> lookupImei(
            @AuthenticationPrincipal User currentUser,
            @PathVariable String imei,
            @RequestParam(required = false) Long storeId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(rmaService.lookupSoldImeiForRma(currentUser, imei, storeId)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<RmaService.RmaDto>>> listRmaRequests(
            @AuthenticationPrincipal User currentUser,
            @RequestParam(required = false) Long storeId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(rmaService.listRmaRequests(currentUser, storeId)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<RmaService.RmaDto>> createAndExecuteRma(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody RmaService.CreateRmaRequestInput req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(
                "Đã xử lý hoàn tất yêu cầu đổi/trả bảo hành RMA.",
                rmaService.executeRmaProcess(currentUser, req)
        ));
    }

    @GetMapping(value = "/{id}/print", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<byte[]> printRmaReceipt(@PathVariable Long id) {
        String html = rmaService.renderPrintableRmaReceiptHtml(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/html; charset=UTF-8")
                .body(html.getBytes(StandardCharsets.UTF_8));
    }
}
