package com.mobileshop.backend.controller;

import com.mobileshop.backend.dto.response.ApiResponse;
import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.service.VatInvoiceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class VatInvoiceController {

    private final VatInvoiceService vatInvoiceService;

    @GetMapping("/api/v1/vat/lookup-tax-code/{taxCode}")
    public ResponseEntity<ApiResponse<VatInvoiceService.TaxCodeLookupDto>> lookupTaxCode(
            @PathVariable String taxCode
    ) {
        return ResponseEntity.ok(ApiResponse.ok(vatInvoiceService.lookupBusinessTaxCode(taxCode)));
    }

    @GetMapping("/api/v1/vat/orders/{orderId}")
    public ResponseEntity<ApiResponse<VatInvoiceService.VatInvoiceDto>> getInvoiceByOrder(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                vatInvoiceService.getInvoiceByOrderForCustomerOrStaff(currentUser, orderId).orElse(null)
        ));
    }

    @GetMapping(value = "/api/v1/vat/invoices/{invoiceId}/pdf", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<byte[]> downloadPrintableInvoicePdfView(@PathVariable Long invoiceId) {
        String html = vatInvoiceService.renderPrintableInvoiceHtml(invoiceId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/html; charset=UTF-8")
                .body(html.getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping(value = "/api/v1/vat/invoices/{invoiceId}/xml", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<byte[]> downloadInvoiceXml(@PathVariable Long invoiceId) {
        String xml = vatInvoiceService.renderInvoiceXml(invoiceId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "application/xml; charset=UTF-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"vat-invoice-" + invoiceId + ".xml\"")
                .body(xml.getBytes(StandardCharsets.UTF_8));
    }

    // --- ADMIN VAT MANAGEMENT ---

    @GetMapping("/api/v1/admin/vat-invoices")
    public ResponseEntity<ApiResponse<List<VatInvoiceService.VatInvoiceDto>>> getAllInvoicesAdmin(
            @AuthenticationPrincipal User admin
    ) {
        return ResponseEntity.ok(ApiResponse.ok(vatInvoiceService.getAllInvoicesAdmin(admin)));
    }

    @PostMapping("/api/v1/admin/vat-invoices/orders/{orderId}/issue")
    public ResponseEntity<ApiResponse<VatInvoiceService.VatInvoiceDto>> issueInvoiceAdmin(
            @AuthenticationPrincipal User admin,
            @PathVariable Long orderId,
            @Valid @RequestBody(required = false) VatInvoiceService.VatInvoiceRequestInput optionalInput
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Đã xử lý phát hành hóa đơn điện tử GTGT.",
                vatInvoiceService.issueOrRetryByAdmin(admin, orderId, optionalInput)
        ));
    }
}
