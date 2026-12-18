package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.Voucher;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface VoucherRepository extends JpaRepository<Voucher, Long> {

    Optional<Voucher> findByCodeIgnoreCase(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM Voucher v WHERE UPPER(v.code) = UPPER(:code)")
    Optional<Voucher> findByCodeForUpdate(@Param("code") String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM Voucher v WHERE v.id = :id")
    Optional<Voucher> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT v FROM Voucher v
            WHERE v.isActive = true
              AND v.startAt <= :now
              AND v.endAt > :now
              AND v.usedCount < v.totalQuota
            ORDER BY v.discountValue DESC, v.id ASC
            """)
    List<Voucher> findAvailableVouchers(@Param("now") Instant now);

    List<Voucher> findAllByOrderByCreatedAtDescIdDesc();

    boolean existsByCodeIgnoreCase(String code);
}
