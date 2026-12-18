package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

@Entity
@Table(name = "payment_transactions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "transaction_code", length = 60, nullable = false, unique = true)
    private String transactionCode;

    @Column(name = "payment_provider", length = 30, nullable = false)
    private String paymentProvider;

    @Column(name = "amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "status", length = 20, nullable = false)
    @Builder.Default
    private String status = "PENDING";

    @Column(name = "vietqr_string", columnDefinition = "TEXT")
    private String vietqrString;

    @Column(name = "bank_account_no", length = 50)
    private String bankAccountNo;

    @Column(name = "transfer_content", length = 100)
    private String transferContent;

    @Column(name = "gateway_transaction_id", length = 100, unique = true)
    private String gatewayTransactionId;

    @Column(name = "ipn_signature_verified", nullable = false)
    @Builder.Default
    private Boolean ipnSignatureVerified = false;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_callback_payload", columnDefinition = "jsonb")
    private Map<String, Object> rawCallbackPayload;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
