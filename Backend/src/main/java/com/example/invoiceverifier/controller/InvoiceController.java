package com.example.invoiceverifier.controller;

import com.example.invoiceverifier.dto.UpdateInvoiceRequest;
import com.example.invoiceverifier.model.AuditLog;
import com.example.invoiceverifier.model.Invoice;
import com.example.invoiceverifier.model.InvoiceStatus;
import com.example.invoiceverifier.service.InvoiceService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/invoices")
@CrossOrigin(origins = {"http://localhost:4200"})
public class InvoiceController {

    private final InvoiceService invoiceService;

    public InvoiceController(InvoiceService invoiceService) {
        this.invoiceService = invoiceService;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Invoice> uploadInvoice(@RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(invoiceService.uploadAndProcess(file));
    }

    @GetMapping
    public ResponseEntity<List<Invoice>> listInvoices() {
        return ResponseEntity.ok(invoiceService.getAllInvoices());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Invoice> getInvoice(@PathVariable Long id) {
        return ResponseEntity.ok(invoiceService.getInvoice(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Invoice> updateInvoice(@PathVariable Long id, @RequestBody UpdateInvoiceRequest request) {
        return ResponseEntity.ok(invoiceService.updateInvoice(id, request));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<Invoice> approveInvoice(
            @PathVariable Long id,
            @RequestParam(defaultValue = "Accounts Clerk") String clerkName,
            @RequestParam(defaultValue = "false") boolean forceApprove
    ) {
        return ResponseEntity.ok(invoiceService.updateStatus(id, InvoiceStatus.APPROVED, clerkName, forceApprove));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<Invoice> rejectInvoice(
            @PathVariable Long id,
            @RequestParam(defaultValue = "Accounts Clerk") String clerkName
    ) {
        return ResponseEntity.ok(invoiceService.updateStatus(id, InvoiceStatus.REJECTED, clerkName, false));
    }

    @GetMapping("/{id}/audit")
    public ResponseEntity<List<AuditLog>> getAuditLogs(@PathVariable Long id) {
        return ResponseEntity.ok(invoiceService.getAuditLogs(id));
    }

    @GetMapping(value = "/export/csv", produces = "text/csv")
    public ResponseEntity<String> exportApprovedCsv() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=approved-invoices.csv")
                .body(invoiceService.exportApprovedAsCsv());
    }
}