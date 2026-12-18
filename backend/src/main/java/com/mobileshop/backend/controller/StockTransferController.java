package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.StockTransferService;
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
import java.util.Map;

@RestController
@RequestMapping("/api/v1/transfers")
@RequiredArgsConstructor
public class StockTransferController {

    private final StockTransferService stockTransferService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<StockTransferService.StockTransferDto>>> listTransfers(
            @AuthenticationPrincipal User currentUser,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) String status
    ) {
        return ResponseEntity.ok(ApiResponse.ok(stockTransferService.listTransfers(currentUser, storeId, status)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<StockTransferService.StockTransferDto>> getTransferDetail(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(stockTransferService.getTransferDetail(currentUser, id)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<StockTransferService.StockTransferDto>> createTransfer(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody StockTransferService.CreateTransferRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(
                "Đã tạo lệnh điều chuyển kho nội bộ.",
                stockTransferService.createTransfer(currentUser, req)
        ));
    }

    @PostMapping("/{id}/hold")
    public ResponseEntity<ApiResponse<StockTransferService.StockTransferDto>> holdStockAtSource(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã tiếp nhận lệnh và khóa giữ tồn kho xuất điều chuyển.",
                stockTransferService.holdStockAtSourceStore(currentUser, id)
        ));
    }

    @PostMapping("/{id}/items/{itemId}/scan-out")
    public ResponseEntity<ApiResponse<StockTransferService.StockTransferDto>> scanOutSerial(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long id,
            @PathVariable Long itemId,
            @Valid @RequestBody StockTransferService.ScanTransferImeiRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã quét mã IMEI xuất điều chuyển.",
                stockTransferService.scanOutSerialAtSourceStore(currentUser, id, itemId, req)
        ));
    }

    @PostMapping("/{id}/dispatch")
    public ResponseEntity<ApiResponse<StockTransferService.StockTransferDto>> dispatchTransfer(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã xác nhận bàn giao vận chuyển liên chi nhánh.",
                stockTransferService.dispatchTransferFromSourceStore(currentUser, id)
        ));
    }

    @PostMapping("/{id}/receive")
    public ResponseEntity<ApiResponse<StockTransferService.StockTransferDto>> receiveTransfer(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long id,
            @RequestBody(required = false) StockTransferService.ReceiveTransferRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã đối soát nhận hàng và hoàn tất điều chuyển kho.",
                stockTransferService.receiveAndCompleteAtDestinationStore(currentUser, id, req)
        ));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<StockTransferService.StockTransferDto>> cancelTransfer(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body
    ) {
        String reason = body != null ? body.get("reason") : null;
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã hủy phiếu điều chuyển kho và giải phóng tồn giữ chỗ.",
                stockTransferService.cancelTransfer(currentUser, id, reason)
        ));
    }

    @GetMapping(value = "/{id}/print", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<byte[]> printTransferNote(@PathVariable Long id) {
        String html = stockTransferService.renderPrintableTransferNoteHtml(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/html; charset=UTF-8")
                .body(html.getBytes(StandardCharsets.UTF_8));
    }
}
