package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.Supplier;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.InventoryAndReceiptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "CN 37 - Quản lý Nhập kho, Nhà Cung cấp & Khai báo Lô N IMEI Đầu vào (Barcode / Excel)",
    description = "Tạo phiếu nhập kho, tải template Excel (.xlsx), upload/kiểm tra Luhn 15 số cho lô N mã IMEI và in phiếu nhập"
)
public class GoodsReceiptController {

    private final InventoryAndReceiptService service;

    @GetMapping("/suppliers")
    @Operation(summary = "1. Lấy danh sách nhà cung cấp / nhà phân phối")
    public ResponseEntity<ApiResponse<List<Supplier>>> getSuppliers(
            @AuthenticationPrincipal User currentUser
    ) {
        return ResponseEntity.ok(ApiResponse.<List<Supplier>>builder()
                .status(200)
                .message("Lấy danh sách nhà cung cấp thành công.")
                .data(service.getSuppliers(currentUser))
                .build());
    }

    @PostMapping("/suppliers")
    @Operation(summary = "2. Thêm mới nhà cung cấp / nhà phân phối")
    public ResponseEntity<ApiResponse<Supplier>> createSupplier(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody InventoryAndReceiptService.CreateSupplierRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<Supplier>builder()
                .status(201)
                .message("Thêm nhà cung cấp mới thành công.")
                .data(service.createSupplier(currentUser, request))
                .build());
    }

    @GetMapping("/goods-receipts/imei-template")
    @Operation(summary = "3. Tải xuống tệp Excel mẫu (.xlsx) chuẩn khai báo danh sách lô N mã IMEI")
    public ResponseEntity<byte[]> downloadImeiTemplate() {
        byte[] bytes = service.generateImeiExcelTemplate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Mau_Nhap_Kho_Lo_IMEI_15_So.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @PostMapping(value = "/goods-receipts/parse-imei-excel", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "4. Tải lên tệp Excel (.xlsx) / CSV để kiểm tra tự động thuật toán Luhn 15 số & trùng lặp cho lô IMEI")
    public ResponseEntity<ApiResponse<InventoryAndReceiptService.ExcelImeiParseResultDto>> parseImeiExcel(
            @AuthenticationPrincipal User currentUser,
            @RequestParam("file") MultipartFile file
    ) {
        InventoryAndReceiptService.ExcelImeiParseResultDto result = service.parseAndValidateImeiFile(currentUser, file);
        return ResponseEntity.ok(ApiResponse.<InventoryAndReceiptService.ExcelImeiParseResultDto>builder()
                .status(200)
                .message("Đã phân tích tệp IMEI: " + result.getValidImeis().size() + " mã hợp lệ, "
                        + result.getInvalidEntries().size() + " mã lỗi.")
                .data(result)
                .build());
    }

    @PostMapping("/goods-receipts")
    @Operation(summary = "5. Xác nhận tạo Phiếu nhập kho (tăng quantity +N & nạp toàn bộ N mã IMEI vào product_serials IN_STOCK)")
    public ResponseEntity<ApiResponse<InventoryAndReceiptService.GoodsReceiptDetailDto>> createGoodsReceipt(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody InventoryAndReceiptService.CreateGoodsReceiptRequest request
    ) {
        InventoryAndReceiptService.GoodsReceiptDetailDto created = service.createGoodsReceipt(currentUser, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<InventoryAndReceiptService.GoodsReceiptDetailDto>builder()
                .status(201)
                .message("Tạo Phiếu nhập kho " + created.getReceiptCode() + " thành công!")
                .data(created)
                .build());
    }

    @GetMapping("/goods-receipts")
    @Operation(summary = "6. Xem danh sách Phiếu nhập kho (STAFF khóa theo store_id; ADMIN xem toàn chuỗi)")
    public ResponseEntity<ApiResponse<List<InventoryAndReceiptService.GoodsReceiptDetailDto>>> getGoodsReceipts(
            @AuthenticationPrincipal User currentUser,
            @RequestParam(required = false) Long storeId
    ) {
        return ResponseEntity.ok(ApiResponse.<List<InventoryAndReceiptService.GoodsReceiptDetailDto>>builder()
                .status(200)
                .message("Lấy danh sách phiếu nhập kho thành công.")
                .data(service.getGoodsReceipts(currentUser, storeId))
                .build());
    }

    @GetMapping("/goods-receipts/{receiptId}")
    @Operation(summary = "7. Xem chi tiết & dữ liệu in Phiếu nhập kho kèm phụ lục danh sách N mã IMEI")
    public ResponseEntity<ApiResponse<InventoryAndReceiptService.GoodsReceiptDetailDto>> getGoodsReceiptDetail(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long receiptId
    ) {
        return ResponseEntity.ok(ApiResponse.<InventoryAndReceiptService.GoodsReceiptDetailDto>builder()
                .status(200)
                .message("Lấy chi tiết phiếu nhập kho thành công.")
                .data(service.getGoodsReceiptDetail(currentUser, receiptId))
                .build());
    }
}
