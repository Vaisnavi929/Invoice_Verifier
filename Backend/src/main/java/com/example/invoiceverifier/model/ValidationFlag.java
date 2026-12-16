package com.example.invoiceverifier.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

@Entity
@Table(name = "validation_flags")
public class ValidationFlag {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id", nullable = false)
    @JsonIgnore
    private Invoice invoice;

    @Column(name = "code", nullable = false, length = 60)
    private String code;

    @Column(name = "severity", nullable = false, length = 20)
    private String severity; // BLOCKING, WARNING, INFO

    @Column(name = "message", nullable = false, columnDefinition = "TEXT")
    private String message;

    public ValidationFlag() {}

    public ValidationFlag(String code, String severity, String message) {
        this.code = code;
        this.severity = severity;
        this.message = message;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Invoice getInvoice() { return invoice; }
    public void setInvoice(Invoice invoice) { this.invoice = invoice; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getSeverity() { return severity; }
    public void setSeverity(String severity) { this.severity = severity; }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
}