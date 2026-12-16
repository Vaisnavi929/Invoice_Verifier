package com.example.invoiceverifier.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.math.BigDecimal;

@ConfigurationProperties(prefix = "council")
public record CouncilPolicyProperties(
        BigDecimal approvalThreshold,
        int invoiceMaxAgeDays,
        double minAiConfidence
) {
    public CouncilPolicyProperties {
        if (approvalThreshold == null) {
            approvalThreshold = new BigDecimal("5000.00");
        }
        if (invoiceMaxAgeDays <= 0) {
            invoiceMaxAgeDays = 90;
        }
        if (minAiConfidence <= 0) {
            minAiConfidence = 0.85;
        }
    }
}