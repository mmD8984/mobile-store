package com.mobileshop.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "phone_number", length = 20, unique = true)
    private String phoneNumber;

    @Column(name = "is_phone_verified", nullable = false)
    @Builder.Default
    private Boolean isPhoneVerified = false;

    @Column(name = "email", length = 150, unique = true)
    private String email;

    @Column(name = "is_email_verified", nullable = false)
    @Builder.Default
    private Boolean isEmailVerified = false;

    @Column(name = "google_sub", length = 100, unique = true)
    private String googleSub;

    @Column(name = "full_name", length = 150, nullable = false)
    private String fullName;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(name = "avatar_url", length = 500)
    private String avatarUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", length = 30, nullable = false)
    @Builder.Default
    private Role role = Role.CUSTOMER;

    @Column(name = "employee_code", length = 30, unique = true)
    private String employeeCode;

    @Column(name = "job_title", length = 100)
    private String jobTitle;

    @Column(name = "store_id")
    private Long storeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20, nullable = false)
    @Builder.Default
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "token_version", nullable = false)
    @Builder.Default
    private Integer tokenVersion = 1;

    @Column(name = "loyalty_tier_id")
    private Short loyaltyTierId;

    @Column(name = "loyalty_points", nullable = false)
    @Builder.Default
    private Integer loyaltyPoints = 0;

    @Column(name = "annual_spend", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal annualSpend = BigDecimal.ZERO;

    @Column(name = "lifetime_spend", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal lifetimeSpend = BigDecimal.ZERO;

    @Column(name = "completed_orders_count", nullable = false)
    @Builder.Default
    private Integer completedOrdersCount = 0;

    @Column(name = "cancelled_orders_count", nullable = false)
    @Builder.Default
    private Integer cancelledOrdersCount = 0;

    @Column(name = "customer_tags", length = 255)
    private String customerTags;

    @Column(name = "internal_care_notes", columnDefinition = "TEXT")
    private String internalCareNotes;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
