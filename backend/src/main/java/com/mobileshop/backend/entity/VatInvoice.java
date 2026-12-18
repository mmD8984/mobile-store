package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Entity
@Table(name = "vat_invoices")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VatInvoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false, unique = true)
    private Long orderId;

    @Column(name = "buyer_tax_code", length = 30, nullable = false)
    private String buyerTaxCode;

    @Column(name = "buyer_company_name", length = 255, nullable = false)
    private String buyerCompanyName;

    @Column(name = "buyer_address", length = 300, nullable = false)
    private String buyerAddress;

    @Column(name = "receiver_email", length = 150, nullable = false)
    private String receiverEmail;

    @Column(name = "provider", length = 30, nullable = false)
    @Builder.Default
    private String provider = "MISA_MEINVOICE";

    @Column(name = "invoice_template_code", length = 30)
    private String invoiceTemplateCode;

    @Column(name = "invoice_series", length = 30)
    private String invoiceSeries;

    @Column(name = "invoice_number", length = 30)
    private String invoiceNumber;

    @Column(name = "tax_authority_code", length = 100)
    private String taxAuthorityCode;

    @Column(name = "amount_before_vat", nullable = false, precision = 15, scale = 2)
    private BigDecimal amountBeforeVat;

    @Column(name = "total_vat_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalVatAmount;

    @Column(name = "total_amount_with_vat", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalAmountWithVat;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "vat_breakdown", columnDefinition = "jsonb", nullable = false)
    @Builder.Default
    private List<Map<String, Object>> vatBreakdown = new ArrayList<>();

    @Column(name = "pdf_download_url", length = 500)
    private String pdfDownloadUrl;

    @Column(name = "xml_download_url", length = 500)
    private String xmlDownloadUrl;

    @Column(name = "status", length = 20, nullable = false)
    @Builder.Default
    private String status = "PENDING";

    @Column(name = "issued_at")
    private Instant issuedAt;

    @Column(name = "email_sent_at")
    private Instant emailSentAt;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
