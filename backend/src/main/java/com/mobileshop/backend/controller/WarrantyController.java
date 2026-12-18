package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.service.WarrantyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/warranty")
@RequiredArgsConstructor
@Tag(
    name = "CN 12 - Tra cứu Bảo hành Điện tử theo Mã IMEI / Serial (Hỗ trợ 1-N IMEI)",
    description = "Tra cứu thông tin bảo hành điện tử công khai 24/7 theo mã IMEI 15 số hoặc theo SĐT + Mã đơn hàng"
)
public class WarrantyController {

    private final WarrantyService warrantyService;

    @GetMapping("/lookup")
    @Operation(summary = "Tra cứu bảo hành điện tử theo Mã IMEI 15 số HOẶC theo SĐT + Mã đơn hàng")
    public ResponseEntity<ApiResponse<List<WarrantyService.WarrantyRecordDto>>> lookupWarranty(
            @RequestParam(required = false) String imei,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String orderCode
    ) {
        List<WarrantyService.WarrantyRecordDto> records;
        if (imei != null && !imei.isBlank()) {
            records = warrantyService.lookupByImei(imei);
        } else if (phone != null && !phone.isBlank() && orderCode != null && !orderCode.isBlank()) {
            records = warrantyService.lookupByPhoneAndOrderCode(phone, orderCode);
        } else {
            throw new AppException(HttpStatus.BAD_REQUEST, "MISSING_LOOKUP_PARAMS",
                    "Vui lòng nhập Mã IMEI 15 chữ số hoặc nhập đầy đủ Số điện thoại + Mã đơn hàng để tra cứu bảo hành.");
        }

        return ResponseEntity.ok(ApiResponse.<List<WarrantyService.WarrantyRecordDto>>builder()
                .status(200)
                .message("Tra cứu thông tin bảo hành điện tử thành công (" + records.size() + " thiết bị).")
                .data(records)
                .build());
    }
}
