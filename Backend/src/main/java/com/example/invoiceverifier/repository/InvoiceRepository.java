package com.example.invoiceverifier.repository;

import com.example.invoiceverifier.model.Invoice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    List<Invoice> findAllByOrderByCreatedAtDesc();

    List<Invoice> findByFileHash(String fileHash);

    List<Invoice> findByNormalizedVendorNameAndNormalizedInvoiceNumber(
            String normalizedVendorName,
            String normalizedInvoiceNumber
    );

    @Query("""
        SELECT i FROM Invoice i
        WHERE i.normalizedVendorName = :vendor
          AND i.totalAmount = :total
          AND i.invoiceDate BETWEEN :startDate AND :endDate
    """)
    List<Invoice> findFuzzyDuplicates(
            @Param("vendor") String normalizedVendorName,
            @Param("total") BigDecimal totalAmount,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );
}