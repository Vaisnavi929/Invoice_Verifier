package com.example.invoiceverifier.repository;

import com.example.invoiceverifier.model.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    List<AuditLog> findByInvoiceIdOrderByCreatedAtDesc(Long invoiceId);
}