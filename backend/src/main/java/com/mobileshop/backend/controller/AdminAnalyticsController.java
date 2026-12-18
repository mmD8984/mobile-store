package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.AdminAnalyticsAndCustomer360Service;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import lombok.RequiredArgsConstructor;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminAnalyticsController {

    private final AdminAnalyticsAndCustomer360Service analyticsService;

    // --- CN 35: CUSTOMER 360 ---

    @GetMapping("/customers")
    public ResponseEntity<ApiResponse<List<AdminAnalyticsAndCustomer360Service.Customer360SummaryItemDto>>> listCustomers(
            @AuthenticationPrincipal User admin,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String tierCode,
            @RequestParam(required = false) String status
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                analyticsService.listCustomers360(admin, keyword, tierCode, status)
        ));
    }

    @GetMapping("/customers/{customerId}")
    public ResponseEntity<ApiResponse<AdminAnalyticsAndCustomer360Service.Customer360DetailDto>> getCustomerDetail(
            @AuthenticationPrincipal User admin,
            @PathVariable Long customerId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(analyticsService.getCustomer360Detail(admin, customerId)));
    }

    @PatchMapping("/customers/{customerId}/care-notes")
    public ResponseEntity<ApiResponse<AdminAnalyticsAndCustomer360Service.Customer360DetailDto>> updateCustomerCareNotes(
            @AuthenticationPrincipal User admin,
            @PathVariable Long customerId,
            @RequestBody AdminAnalyticsAndCustomer360Service.UpdateCustomerCareNoteRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã lưu ghi chú chăm sóc khách hàng nội bộ.",
                analyticsService.updateCustomerCareNotes(admin, customerId, req)
        ));
    }

    @PatchMapping("/customers/{customerId}/status")
    public ResponseEntity<ApiResponse<AdminAnalyticsAndCustomer360Service.Customer360DetailDto>> updateCustomerStatus(
            @AuthenticationPrincipal User admin,
            @PathVariable Long customerId,
            @RequestBody AdminAnalyticsAndCustomer360Service.UpdateCustomerStatusRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã cập nhật trạng thái hoạt động của tài khoản khách hàng.",
                analyticsService.updateCustomerAccountStatus(admin, customerId, req)
        ));
    }

    // --- CN 36: DASHBOARD KPI & O2O REVENUE ATTRIBUTION ---

    @GetMapping("/dashboard/kpi")
    public ResponseEntity<ApiResponse<AdminAnalyticsAndCustomer360Service.DashboardKpiReportDto>> getDashboardKpi(
            @AuthenticationPrincipal User admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String orderChannel
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                analyticsService.getDashboardKpiReport(admin, startDate, endDate, storeId, categoryId, orderChannel)
        ));
    }

    @GetMapping("/dashboard/export-excel")
    public ResponseEntity<byte[]> exportDashboardExcel(
            @AuthenticationPrincipal User admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String orderChannel
    ) {
        byte[] xlsx = analyticsService.exportDashboardExcel(admin, startDate, endDate, storeId, categoryId, orderChannel);
        String filename = "bao-cao-doanh-thu-o2o-" + LocalDate.now() + ".xlsx";
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(xlsx);
    }
}
