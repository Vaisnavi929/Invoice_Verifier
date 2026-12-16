package com.example.invoiceverifier.service;

import com.example.invoiceverifier.dto.ExtractedInvoiceDto;
import com.example.invoiceverifier.dto.UpdateInvoiceRequest;
import com.example.invoiceverifier.model.*;
import com.example.invoiceverifier.repository.AuditLogRepository;
import com.example.invoiceverifier.repository.InvoiceRepository;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

@Service
public class InvoiceService {

    private final InvoiceRepository invoiceRepository;
    private final AuditLogRepository auditLogRepository;
    private final GeminiExtractionService geminiExtractionService;
    private final InvoiceVerificationService verificationService;

    public InvoiceService(
            InvoiceRepository invoiceRepository,
            AuditLogRepository auditLogRepository,
            GeminiExtractionService geminiExtractionService,
            InvoiceVerificationService verificationService
    ) {
        this.invoiceRepository = invoiceRepository;
        this.auditLogRepository = auditLogRepository;
        this.geminiExtractionService = geminiExtractionService;
        this.verificationService = verificationService;
    }

    @Transactional
    public Invoice uploadAndProcess(MultipartFile file) {
        try {
            byte[] bytes = file.getBytes();
            String mimeType = file.getContentType() != null ? file.getContentType() : "application/pdf";

            if ("application/pdf".equalsIgnoreCase(mimeType)) {
                try (PDDocument doc = Loader.loadPDF(bytes)) {
                    if (doc.getNumberOfPages() == 0) {
                        throw new IllegalArgumentException("Uploaded PDF has zero pages.");
                    }
                }
            }

            String fileHash = sha256(bytes);
            GeminiExtractionService.ExtractionResult extraction = geminiExtractionService.extractInvoice(bytes, mimeType);
            ExtractedInvoiceDto dto = extraction.dto();

            Invoice invoice = new Invoice();
            invoice.setFileName(file.getOriginalFilename() != null ? file.getOriginalFilename() : "invoice");
            invoice.setFileHash(fileHash);
            invoice.setMimeType(mimeType);
            invoice.setVendorName(blankToNull(dto.vendorName()));
            invoice.setInvoiceNumber(blankToNull(dto.invoiceNumber()));
            invoice.setPoNumber(blankToNull(dto.poNumber()));
            invoice.setInvoiceDate(parseDate(dto.invoiceDate()));
            invoice.setDueDate(parseDate(dto.dueDate()));
            invoice.setCurrency(dto.currency() != null ? dto.currency() : "GBP");
            invoice.setSubtotal(dto.subtotal());
            invoice.setTaxAmount(dto.taxAmount());
            invoice.setTotalAmount(dto.totalAmount());
            invoice.setAiConfidenceScore(dto.confidenceScore());
            invoice.setScanQualityNotes(dto.scanQualityNotes());
            invoice.setRawAiJson(extraction.rawJson());
            invoice.setStatus(InvoiceStatus.PENDING_REVIEW);

            if (dto.lineItems() != null) {
                for (ExtractedInvoiceDto.LineItemDto itemDto : dto.lineItems()) {
                    InvoiceLineItem item = new InvoiceLineItem();
                    item.setDescription(itemDto.description());
                    item.setQuantity(itemDto.quantity());
                    item.setUnitPrice(itemDto.unitPrice());
                    item.setLineTotal(itemDto.lineTotal());
                    invoice.addLineItem(item);
                }
            }

            verificationService.verify(invoice);
            Invoice saved = invoiceRepository.save(invoice);

            auditLogRepository.save(new AuditLog(
                    saved.getId(), "UPLOADED_AND_EXTRACTED", null, null,
                    "Risk=" + saved.getRiskLevel(), "SYSTEM_AI"
            ));

            return saved;
        } catch (Exception e) {
            throw new RuntimeException("Invoice processing failed: " + e.getMessage(), e);
        }
    }

    public List<Invoice> getAllInvoices() {
        return invoiceRepository.findAllByOrderByCreatedAtDesc();
    }

    public Invoice getInvoice(Long id) {
        return invoiceRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Invoice not found: " + id));
    }

    public List<AuditLog> getAuditLogs(Long invoiceId) {
        return auditLogRepository.findByInvoiceIdOrderByCreatedAtDesc(invoiceId);
    }

    @Transactional
    public Invoice updateInvoice(Long id, UpdateInvoiceRequest req) {
        Invoice invoice = getInvoice(id);
        String clerk = (req.clerkName() != null && !req.clerkName().isBlank()) ? req.clerkName() : "Accounts Clerk";

        String cleanVendor = blankToNull(req.vendorName());
        String cleanInvNum = blankToNull(req.invoiceNumber());
        String cleanPo = blankToNull(req.poNumber());
        String cleanCurrency = blankToNull(req.currency());

        logChangeIfDifferent(id, "vendorName", invoice.getVendorName(), cleanVendor, clerk);
        logChangeIfDifferent(id, "invoiceNumber", invoice.getInvoiceNumber(), cleanInvNum, clerk);
        logChangeIfDifferent(id, "poNumber", invoice.getPoNumber(), cleanPo, clerk);
        logChangeIfDifferent(id, "invoiceDate", invoice.getInvoiceDate(), req.invoiceDate(), clerk);
        logChangeIfDifferent(id, "dueDate", invoice.getDueDate(), req.dueDate(), clerk);
        logChangeIfDifferent(id, "currency", invoice.getCurrency(), cleanCurrency, clerk);
        logAmountChangeIfDifferent(id, "subtotal", invoice.getSubtotal(), req.subtotal(), clerk);
        logAmountChangeIfDifferent(id, "taxAmount", invoice.getTaxAmount(), req.taxAmount(), clerk);
        logAmountChangeIfDifferent(id, "totalAmount", invoice.getTotalAmount(), req.totalAmount(), clerk);

        invoice.setVendorName(cleanVendor);
        invoice.setInvoiceNumber(cleanInvNum);
        invoice.setPoNumber(cleanPo);
        invoice.setInvoiceDate(req.invoiceDate());
        invoice.setDueDate(req.dueDate());
        if (cleanCurrency != null) invoice.setCurrency(cleanCurrency);
        invoice.setSubtotal(req.subtotal());
        invoice.setTaxAmount(req.taxAmount());
        invoice.setTotalAmount(req.totalAmount());

        if (req.lineItems() != null) {
            invoice.getLineItems().clear();
            for (UpdateInvoiceRequest.LineItemUpdate li : req.lineItems()) {
                InvoiceLineItem item = new InvoiceLineItem();
                item.setDescription(li.description());
                item.setQuantity(li.quantity());
                item.setUnitPrice(li.unitPrice());
                item.setLineTotal(li.lineTotal());
                invoice.addLineItem(item);
            }
        }

        verificationService.verify(invoice);

        // If a previously approved invoice now fails checks after editing, reset to PENDING_REVIEW
        if (invoice.getStatus() == InvoiceStatus.APPROVED && invoice.getRiskLevel() != RiskLevel.SAFE_TO_APPROVE) {
            auditLogRepository.save(new AuditLog(
                    id, "STATUS_RESET_ON_EDIT", "status",
                    InvoiceStatus.APPROVED.name(), InvoiceStatus.PENDING_REVIEW.name(), "SYSTEM_VERIFIER"
            ));
            invoice.setStatus(InvoiceStatus.PENDING_REVIEW);
        }

        return invoiceRepository.save(invoice);
    }

    @Transactional
    public Invoice updateStatus(Long id, InvoiceStatus newStatus, String clerkName, boolean forceApprove) {
        Invoice invoice = getInvoice(id);
        if (newStatus == InvoiceStatus.APPROVED && invoice.getRiskLevel() == RiskLevel.BLOCKED && !forceApprove) {
            throw new IllegalStateException("Cannot approve a BLOCKED invoice without clerk override.");
        }

        String clerk = (clerkName != null && !clerkName.isBlank()) ? clerkName : "Accounts Clerk";
        String oldStatus = invoice.getStatus().name();
        invoice.setStatus(newStatus);

        if (newStatus == InvoiceStatus.APPROVED && forceApprove && invoice.getRiskLevel() == RiskLevel.BLOCKED) {
            invoice.setRiskLevel(RiskLevel.OVERRIDDEN);
            invoice.addFlag(new ValidationFlag(
                    "CLERK_OVERRIDE",
                    "INFO",
                    "Blocking flags overridden and approved for payment by " + clerk + "."
            ));
        }

        Invoice saved = invoiceRepository.save(invoice);

        String action = (newStatus == InvoiceStatus.APPROVED && forceApprove) ? "OVERRIDE_APPROVED" : "STATUS_CHANGED";
        auditLogRepository.save(new AuditLog(
                id, action, "status", oldStatus, newStatus.name(), clerk
        ));
        return saved;
    }

    public String exportApprovedAsCsv() {
        StringBuilder sb = new StringBuilder();
        sb.append("ID,Vendor,InvoiceNumber,PONumber,InvoiceDate,DueDate,Currency,Subtotal,Tax,Total,Status\n");
        invoiceRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(inv -> inv.getStatus() == InvoiceStatus.APPROVED)
                .forEach(inv -> sb.append(String.format("%d,\"%s\",\"%s\",\"%s\",%s,%s,%s,%s,%s,%s,%s\n",
                        inv.getId(),
                        safeCsv(inv.getVendorName()),
                        safeCsv(inv.getInvoiceNumber()),
                        safeCsv(inv.getPoNumber()),
                        inv.getInvoiceDate() != null ? inv.getInvoiceDate() : "",
                        inv.getDueDate() != null ? inv.getDueDate() : "",
                        safeCsv(inv.getCurrency()),
                        inv.getSubtotal() != null ? inv.getSubtotal() : "",
                        inv.getTaxAmount() != null ? inv.getTaxAmount() : "",
                        inv.getTotalAmount() != null ? inv.getTotalAmount() : "",
                        inv.getStatus().name()
                )));
        return sb.toString();
    }

    private void logChangeIfDifferent(Long invoiceId, String field, Object oldVal, Object newVal, String clerk) {
        if (!Objects.equals(oldVal, newVal)) {
            auditLogRepository.save(new AuditLog(
                    invoiceId, "FIELD_EDITED", field,
                    oldVal != null ? oldVal.toString() : null,
                    newVal != null ? newVal.toString() : null,
                    clerk
            ));
        }
    }

    private void logAmountChangeIfDifferent(Long invoiceId, String field, BigDecimal oldVal, BigDecimal newVal, String clerk) {
        boolean equal = (oldVal == null && newVal == null)
                || (oldVal != null && newVal != null && oldVal.compareTo(newVal) == 0);
        if (!equal) {
            auditLogRepository.save(new AuditLog(
                    invoiceId, "FIELD_EDITED", field,
                    oldVal != null ? oldVal.toPlainString() : null,
                    newVal != null ? newVal.toPlainString() : null,
                    clerk
            ));
        }
    }

    private String blankToNull(String val) {
        return (val == null || val.trim().isEmpty()) ? null : val.trim();
    }

    private LocalDate parseDate(String dateStr) {
        if (dateStr == null || dateStr.isBlank()) return null;
        try {
            return LocalDate.parse(dateStr.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private String sha256(byte[] bytes) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(digest.digest(bytes));
    }

    private String safeCsv(String val) {
        return val == null ? "" : val.replace("\"", "\"\"");
    }
}