package com.example.invoiceverifier.service;

import com.example.invoiceverifier.config.CouncilPolicyProperties;
import com.example.invoiceverifier.dto.ExtractedInvoiceDto;
import com.example.invoiceverifier.model.*;
import com.example.invoiceverifier.repository.InvoiceRepository;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

@Service
public class InvoiceVerificationService {

    private static final BigDecimal TOLERANCE = new BigDecimal("0.01");
    private static final BigDecimal MAX_TAX_RATIO = new BigDecimal("0.30");

    private final InvoiceRepository invoiceRepository;
    private final CouncilPolicyProperties policy;
    private final ObjectMapper objectMapper;

    public InvoiceVerificationService(
            InvoiceRepository invoiceRepository,
            CouncilPolicyProperties policy,
            ObjectMapper objectMapper
    ) {
        this.invoiceRepository = invoiceRepository;
        this.policy = policy;
        this.objectMapper = objectMapper;
    }

    public void verify(Invoice invoice) {
        invoice.clearFlags();

        invoice.setCurrency(normalizeCurrency(invoice.getCurrency()));
        invoice.setNormalizedVendorName(normalizeKey(invoice.getVendorName()));
        invoice.setNormalizedInvoiceNumber(normalizeKey(invoice.getInvoiceNumber()));

        checkDocumentValidity(invoice);
        checkRequiredFields(invoice);
        checkDuplicates(invoice);
        checkArithmetic(invoice);
        checkDatesAndPolicy(invoice);
        checkAiConfidence(invoice);

        boolean hasBlocking = invoice.getFlags().stream().anyMatch(f -> "BLOCKING".equals(f.getSeverity()));
        boolean hasWarning = invoice.getFlags().stream().anyMatch(f -> "WARNING".equals(f.getSeverity()));

        if (hasBlocking) {
            invoice.setRiskLevel(RiskLevel.BLOCKED);
        } else if (hasWarning) {
            invoice.setRiskLevel(RiskLevel.NEEDS_REVIEW);
        } else {
            invoice.setRiskLevel(RiskLevel.SAFE_TO_APPROVE);
        }
    }

    private void checkDocumentValidity(Invoice invoice) {
        if (isBlank(invoice.getRawAiJson())) return;

        try {
            ExtractedInvoiceDto raw = objectMapper.readValue(invoice.getRawAiJson(), ExtractedInvoiceDto.class);
            if (Boolean.TRUE.equals(raw.isCancelledOrVoid())) {
                invoice.addFlag(new ValidationFlag(
                        "CANCELLED_OR_VOID_DOCUMENT",
                        "BLOCKING",
                        "Document is marked CANCELLED, VOID, or DRAFT. Do not pay."
                ));
            }
            if (Boolean.TRUE.equals(raw.isAlreadyPaid()) || "RECEIPT".equalsIgnoreCase(raw.documentType())) {
                invoice.addFlag(new ValidationFlag(
                        "ALREADY_PAID_RECEIPT",
                        "BLOCKING",
                        "Document appears to be an already-paid receipt or settled transaction."
                ));
            }
            if ("PROFORMA_OR_QUOTE".equalsIgnoreCase(raw.documentType())) {
                invoice.addFlag(new ValidationFlag(
                        "PROFORMA_OR_QUOTE",
                        "BLOCKING",
                        "Document is a quote or pro-forma invoice, not a valid tax invoice."
                ));
            }
            if ("CREDIT_NOTE".equalsIgnoreCase(raw.documentType())) {
                invoice.addFlag(new ValidationFlag(
                        "CREDIT_NOTE_DETECTED",
                        "BLOCKING",
                        "Credit note detected—route to credit ledger instead of standard payment run."
                ));
            }
        } catch (Exception ignored) {
            // Skip metadata check if raw JSON cannot be parsed
        }
    }

    private void checkRequiredFields(Invoice invoice) {
        if (isBlank(invoice.getVendorName())) {
            invoice.addFlag(new ValidationFlag("MISSING_VENDOR", "BLOCKING", "Vendor name could not be extracted."));
        }
        if (isBlank(invoice.getInvoiceNumber())) {
            invoice.addFlag(new ValidationFlag("MISSING_INVOICE_NUMBER", "BLOCKING", "Invoice number is missing."));
        }
        if (invoice.getTotalAmount() == null) {
            invoice.addFlag(new ValidationFlag("MISSING_TOTAL", "BLOCKING", "Total amount is missing."));
        } else if (invoice.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            invoice.addFlag(new ValidationFlag(
                    "ZERO_OR_NEGATIVE_TOTAL",
                    "BLOCKING",
                    "Total amount is zero or negative (" + invoice.getTotalAmount() + "). Requires manual credit/adjustment handling."
            ));
        }

        if (invoice.getInvoiceDate() == null) {
            invoice.addFlag(new ValidationFlag("MISSING_DATE", "WARNING", "Invoice date is missing."));
        }
        if (isBlank(invoice.getPoNumber())) {
            invoice.addFlag(new ValidationFlag("MISSING_PO_NUMBER", "WARNING", "No Purchase Order (PO) number found on invoice."));
        }
        if (!"GBP".equalsIgnoreCase(invoice.getCurrency())) {
            invoice.addFlag(new ValidationFlag(
                    "FOREIGN_CURRENCY",
                    "WARNING",
                    "Invoice currency is " + invoice.getCurrency() + " (expected GBP). Verify exchange rate and treasury rules."
            ));
        }
    }

    private void checkDuplicates(Invoice invoice) {
        List<Invoice> sameFile = invoiceRepository.findByFileHash(invoice.getFileHash())
                .stream()
                .filter(other -> !other.getId().equals(invoice.getId()))
                .filter(other -> other.getStatus() != InvoiceStatus.REJECTED)
                .toList();

        boolean hasUniqueKey = false;
        if (!isBlank(invoice.getNormalizedVendorName()) && !isBlank(invoice.getNormalizedInvoiceNumber())) {
            List<Invoice> logicalDups = invoiceRepository
                    .findByNormalizedVendorNameAndNormalizedInvoiceNumber(
                            invoice.getNormalizedVendorName(),
                            invoice.getNormalizedInvoiceNumber()
                    )
                    .stream()
                    .filter(other -> !other.getId().equals(invoice.getId()))
                    .filter(other -> other.getStatus() != InvoiceStatus.REJECTED)
                    .toList();

            if (!logicalDups.isEmpty()) {
                invoice.addFlag(new ValidationFlag(
                        "DUPLICATE_INVOICE_NUMBER",
                        "BLOCKING",
                        "Duplicate vendor + invoice number already exists (Invoice ID #" + logicalDups.get(0).getId() + ", status: " + logicalDups.get(0).getStatus() + ")."
                ));
                return;
            }
            hasUniqueKey = true;
        }

        if (!sameFile.isEmpty()) {
            if (hasUniqueKey) {
                invoice.addFlag(new ValidationFlag(
                        "DUPLICATE_FILE_HASH_OVERRIDDEN",
                        "WARNING",
                        "Identical file bytes as Invoice ID #" + sameFile.get(0).getId() + ", but vendor/invoice number is unique."
                ));
            } else {
                invoice.addFlag(new ValidationFlag(
                        "DUPLICATE_FILE_HASH",
                        "BLOCKING",
                        "Exact duplicate file already exists (Invoice ID #" + sameFile.get(0).getId() + ", status: " + sameFile.get(0).getStatus() + ")."
                ));
                return;
            }
        }

        if (!isBlank(invoice.getNormalizedVendorName()) && invoice.getTotalAmount() != null && invoice.getInvoiceDate() != null) {
            List<Invoice> fuzzyDups = invoiceRepository
                    .findFuzzyDuplicates(
                            invoice.getNormalizedVendorName(),
                            invoice.getTotalAmount(),
                            invoice.getInvoiceDate().minusDays(3),
                            invoice.getInvoiceDate().plusDays(3)
                    )
                    .stream()
                    .filter(other -> !other.getId().equals(invoice.getId()))
                    .filter(other -> other.getStatus() != InvoiceStatus.REJECTED)
                    .toList();

            if (!fuzzyDups.isEmpty()) {
                invoice.addFlag(new ValidationFlag(
                        "POTENTIAL_FUZZY_DUPLICATE",
                        "WARNING",
                        "Possible duplicate: same vendor, same total, and invoice date within 3 days of Invoice ID #" + fuzzyDups.get(0).getId() + "."
                ));
            }
        }
    }

    private void checkArithmetic(Invoice invoice) {
        BigDecimal lineItemSum = BigDecimal.ZERO;
        boolean hasLineItems = invoice.getLineItems() != null && !invoice.getLineItems().isEmpty();

        if (!hasLineItems && invoice.getTotalAmount() != null && invoice.getTotalAmount().compareTo(BigDecimal.ZERO) > 0) {
            invoice.addFlag(new ValidationFlag(
                    "NO_LINE_ITEMS",
                    "WARNING",
                    "No itemized line rows were extracted. Verify breakdown manually."
            ));
        }

        if (hasLineItems) {
            for (int i = 0; i < invoice.getLineItems().size(); i++) {
                InvoiceLineItem item = invoice.getLineItems().get(i);
                if (item.getLineTotal() != null) {
                    lineItemSum = lineItemSum.add(item.getLineTotal());
                }
                if (item.getQuantity() != null && item.getQuantity().compareTo(BigDecimal.ZERO) <= 0
                        && item.getLineTotal() != null && item.getLineTotal().compareTo(BigDecimal.ZERO) > 0) {
                    invoice.addFlag(new ValidationFlag(
                            "INVALID_LINE_QUANTITY",
                            "WARNING",
                            "Line item " + (i + 1) + " has zero or negative quantity (" + item.getQuantity() + ")."
                    ));
                }
                if (item.getQuantity() != null && item.getUnitPrice() != null && item.getLineTotal() != null) {
                    BigDecimal expected = item.getQuantity().multiply(item.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
                    if (expected.subtract(item.getLineTotal()).abs().compareTo(TOLERANCE) > 0) {
                        invoice.addFlag(new ValidationFlag(
                                "LINE_ITEM_MATH_MISMATCH",
                                "BLOCKING",
                                "Line item " + (i + 1) + " math mismatch: qty * unitPrice = " + expected + ", but lineTotal = " + item.getLineTotal()
                        ));
                    }
                }
            }

            if (invoice.getSubtotal() != null
                    && lineItemSum.subtract(invoice.getSubtotal()).abs().compareTo(TOLERANCE) > 0) {
                invoice.addFlag(new ValidationFlag(
                        "SUBTOTAL_MISMATCH",
                        "BLOCKING",
                        "Sum of line items (" + lineItemSum + ") does not match subtotal (" + invoice.getSubtotal() + ")."
                ));
            }
        }

        if (invoice.getTaxAmount() != null) {
            if (invoice.getTaxAmount().compareTo(BigDecimal.ZERO) < 0) {
                invoice.addFlag(new ValidationFlag(
                        "NEGATIVE_TAX_AMOUNT",
                        "BLOCKING",
                        "Tax/VAT amount cannot be negative (" + invoice.getTaxAmount() + ")."
                ));
            } else if (invoice.getSubtotal() != null
                    && invoice.getSubtotal().compareTo(BigDecimal.ZERO) > 0
                    && invoice.getTaxAmount().compareTo(invoice.getSubtotal().multiply(MAX_TAX_RATIO)) > 0) {
                invoice.addFlag(new ValidationFlag(
                        "UNUSUAL_TAX_RATE",
                        "WARNING",
                        "Tax/VAT (" + invoice.getTaxAmount() + ") exceeds 30% of subtotal (" + invoice.getSubtotal() + "). Check for decimal OCR error."
                ));
            }
        }

        if (invoice.getSubtotal() != null && invoice.getTotalAmount() != null) {
            BigDecimal tax = invoice.getTaxAmount() != null ? invoice.getTaxAmount() : BigDecimal.ZERO;
            BigDecimal expectedTotal = invoice.getSubtotal().add(tax);
            if (expectedTotal.subtract(invoice.getTotalAmount()).abs().compareTo(TOLERANCE) > 0) {
                invoice.addFlag(new ValidationFlag(
                        "TOTAL_MATH_MISMATCH",
                        "BLOCKING",
                        "Subtotal (" + invoice.getSubtotal() + ") + Tax (" + tax + ") = " + expectedTotal + ", but Total is " + invoice.getTotalAmount()
                ));
            }
        }
    }

    private void checkDatesAndPolicy(Invoice invoice) {
        LocalDate today = LocalDate.now();
        if (invoice.getInvoiceDate() != null) {
            if (invoice.getInvoiceDate().isAfter(today)) {
                invoice.addFlag(new ValidationFlag("FUTURE_INVOICE_DATE", "WARNING", "Invoice date is in the future."));
            }
            if (invoice.getInvoiceDate().isBefore(today.minusDays(policy.invoiceMaxAgeDays()))) {
                invoice.addFlag(new ValidationFlag("STALE_INVOICE", "WARNING", "Invoice is older than " + policy.invoiceMaxAgeDays() + " days."));
            }
            if (invoice.getDueDate() != null) {
                if (invoice.getDueDate().isBefore(invoice.getInvoiceDate())) {
                    invoice.addFlag(new ValidationFlag("INVALID_DUE_DATE", "WARNING", "Due date is earlier than the invoice date."));
                } else if (invoice.getDueDate().isAfter(invoice.getInvoiceDate().plusDays(180))) {
                    invoice.addFlag(new ValidationFlag("EXCESSIVE_PAYMENT_TERMS", "WARNING", "Due date is more than 180 days after invoice date. Check for year typo."));
                }
            }
        }

        if (invoice.getTotalAmount() != null && invoice.getTotalAmount().compareTo(policy.approvalThreshold()) > 0) {
            invoice.addFlag(new ValidationFlag(
                    "HIGH_VALUE_APPROVAL",
                    "WARNING",
                    "Total exceeds council single-clerk threshold of " + policy.approvalThreshold() + ". Requires secondary sign-off."
            ));
        }
    }

    private void checkAiConfidence(Invoice invoice) {
        if (invoice.getAiConfidenceScore() != null && invoice.getAiConfidenceScore() < policy.minAiConfidence()) {
            invoice.addFlag(new ValidationFlag(
                    "LOW_AI_CONFIDENCE",
                    "WARNING",
                    "AI extraction confidence is low (" + Math.round(invoice.getAiConfidenceScore() * 100) + "%). Verify fields against original scan."
            ));
        }
    }

    private String normalizeCurrency(String raw) {
        if (isBlank(raw)) return "GBP";
        String cleaned = raw.trim().toUpperCase();
        return switch (cleaned) {
            case "£", "UKP" -> "GBP";
            case "$", "US$" -> "USD";
            case "€" -> "EUR";
            case "₹", "RS", "RS." -> "INR";
            default -> cleaned;
        };
    }

    private String normalizeKey(String value) {
        if (value == null) return null;
        return value.toUpperCase().replaceAll("[^A-Z0-9]", "");
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}