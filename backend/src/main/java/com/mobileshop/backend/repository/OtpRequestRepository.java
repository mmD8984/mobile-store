package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.OtpPurpose;
import com.mobileshop.backend.entity.OtpRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface OtpRequestRepository extends JpaRepository<OtpRequest, Long> {

    Optional<OtpRequest> findTopByPhoneNumberAndPurposeOrderByCreatedAtDesc(
            String phoneNumber, OtpPurpose purpose);

    Optional<OtpRequest> findTopByPhoneNumberAndPurposeAndIsUsedFalseOrderByCreatedAtDesc(
            String phoneNumber, OtpPurpose purpose);

    Optional<OtpRequest> findTopByEmailAndPurposeAndIsUsedFalseOrderByCreatedAtDesc(
            String email, OtpPurpose purpose);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OtpRequest o SET o.isUsed = true WHERE o.phoneNumber = :phoneNumber AND o.purpose = :purpose AND o.isUsed = false")
    int invalidateActiveOtpsByPhoneAndPurpose(
            @Param("phoneNumber") String phoneNumber,
            @Param("purpose") OtpPurpose purpose);

    long countByPhoneNumberAndCreatedAtAfter(String phoneNumber, Instant after);

    long countByIpAddressAndCreatedAtAfter(String ipAddress, Instant after);

    long countByDeviceFingerprintAndCreatedAtAfter(String deviceFingerprint, Instant after);
}
