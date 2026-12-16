package com.example.invoiceverifier.dto;

import java.math.BigDecimal;
import java.util.List;

public record ExtractedInvoiceDto(
        String vendorName,
        String invoiceNumber,
        String poNumber,
        String invoiceDate,
        String dueDate,
        String currency,
        BigDecimal subtotal,
        BigDecimal taxAmount,
        BigDecimal totalAmount,
        String documentType,
        Boolean isCancelledOrVoid,
        Boolean isAlreadyPaid,
        Double confidenceScore,
        String scanQualityNotes,
        List<LineItemDto> lineItems
) {
    public record LineItemDto(
            String description,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal lineTotal
    ) {}
}