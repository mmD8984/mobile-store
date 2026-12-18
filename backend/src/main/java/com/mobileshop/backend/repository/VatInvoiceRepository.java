package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.VatInvoice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface VatInvoiceRepository extends JpaRepository<VatInvoice, Long> {
    Optional<VatInvoice> findByOrderId(Long orderId);
    List<VatInvoice> findByOrderIdIn(Collection<Long> orderIds);
    List<VatInvoice> findAllByOrderByCreatedAtDescIdDesc();
}
