package com.example.invoiceverifier.service;

import com.example.invoiceverifier.config.GeminiProperties;
import com.example.invoiceverifier.dto.ExtractedInvoiceDto;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Base64;
import java.util.List;
import java.util.Map;

@Service
public class GeminiExtractionService {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final GeminiProperties geminiProperties;

    public GeminiExtractionService(GeminiProperties geminiProperties, ObjectMapper objectMapper) {
        this.geminiProperties = geminiProperties;
        this.objectMapper = objectMapper;
        this.restClient = RestClient.builder()
                .baseUrl(geminiProperties.baseUrl())
                .build();
    }

    public ExtractionResult extractInvoice(byte[] fileBytes, String mimeType) {
        if (geminiProperties.key() == null || geminiProperties.key().isBlank()) {
            throw new IllegalStateException("GEMINI_API_KEY is missing. Add it to your root .env file.");
        }

        String base64Data = Base64.getEncoder().encodeToString(fileBytes);

        String prompt = """
                You are an accounts-payable invoice extraction assistant for a UK city council.
                Extract all invoice fields accurately from the attached PDF or image.
                Rules:
                - Format all dates strictly as YYYY-MM-DD. If a date is missing or unreadable, return null.
                - Return numeric amounts without currency symbols. Keep negative signs for discounts or credit notes.
                - Normalize currency to a 3-letter ISO 4217 code (e.g., GBP, USD, EUR, INR). Convert £ -> GBP, $ -> USD, € -> EUR.
                - Classify documentType as one of: INVOICE, CREDIT_NOTE, PROFORMA_OR_QUOTE, RECEIPT.
                - Set isCancelledOrVoid to true if ANY watermark, ribbon, stamp, or text says CANCELLED, VOID, or DRAFT.
                - Set isAlreadyPaid to true if the document is stamped PAID or contains a completed payment transaction showing zero amount due.
                - Extract every line item visible on the invoice (including discount rows).
                - Set confidenceScore between 0.0 and 1.0 based on legibility and field clarity.
                - In scanQualityNotes, mention any CANCELLED/VOID/PAID stamps, blurriness, skewed text, cut-off edges, or handwriting (or "Clean digital document" if crisp and valid).
                - Never invent values that are not present on the document; use null instead.
                - Set isCancelledOrVoid to true if ANY watermark, ribbon, stamp, or text says CANCELLED, VOID, REFUNDED, or DRAFT.
                """;

        Map<String, Object> requestBody = Map.of(
                "contents", List.of(
                        Map.of("parts", List.of(
                                Map.of("text", prompt),
                                Map.of("inlineData", Map.of(
                                        "mimeType", mimeType,
                                        "data", base64Data
                                ))
                        ))
                ),
                "generationConfig", Map.of(
                        "temperature", 0.0,
                        "responseMimeType", "application/json",
                        "responseSchema", buildResponseSchema()
                )
        );

        String rawResponse = restClient.post()
                .uri("/models/{model}:generateContent?key={key}", geminiProperties.model(), geminiProperties.key())
                .contentType(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .retrieve()
                .body(String.class);

        try {
            JsonNode root = objectMapper.readTree(rawResponse);
            String jsonText = root.path("candidates")
                    .path(0)
                    .path("content")
                    .path("parts")
                    .path(0)
                    .path("text")
                    .asText();

            ExtractedInvoiceDto dto = objectMapper.readValue(jsonText, ExtractedInvoiceDto.class);
            return new ExtractionResult(dto, jsonText);
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse Gemini extraction response: " + e.getMessage(), e);
        }
    }

    private Map<String, Object> buildResponseSchema() {
        Map<String, Object> lineItemSchema = Map.of(
                "type", "OBJECT",
                "properties", Map.of(
                        "description", Map.of("type", "STRING"),
                        "quantity", Map.of("type", "NUMBER", "nullable", true),
                        "unitPrice", Map.of("type", "NUMBER", "nullable", true),
                        "lineTotal", Map.of("type", "NUMBER", "nullable", true)
                )
        );

        return Map.of(
                "type", "OBJECT",
                "properties", Map.ofEntries(
                        Map.entry("vendorName", Map.of("type", "STRING", "nullable", true)),
                        Map.entry("invoiceNumber", Map.of("type", "STRING", "nullable", true)),
                        Map.entry("poNumber", Map.of("type", "STRING", "nullable", true)),
                        Map.entry("invoiceDate", Map.of("type", "STRING", "nullable", true)),
                        Map.entry("dueDate", Map.of("type", "STRING", "nullable", true)),
                        Map.entry("currency", Map.of("type", "STRING", "nullable", true)),
                        Map.entry("subtotal", Map.of("type", "NUMBER", "nullable", true)),
                        Map.entry("taxAmount", Map.of("type", "NUMBER", "nullable", true)),
                        Map.entry("totalAmount", Map.of("type", "NUMBER", "nullable", true)),
                        Map.entry("documentType", Map.of("type", "STRING")),
                        Map.entry("isCancelledOrVoid", Map.of("type", "BOOLEAN")),
                        Map.entry("isAlreadyPaid", Map.of("type", "BOOLEAN")),
                        Map.entry("confidenceScore", Map.of("type", "NUMBER")),
                        Map.entry("scanQualityNotes", Map.of("type", "STRING")),
                        Map.entry("lineItems", Map.of("type", "ARRAY", "items", lineItemSchema))
                ),
                "required", List.of(
                        "documentType", "isCancelledOrVoid", "isAlreadyPaid",
                        "confidenceScore", "scanQualityNotes", "lineItems"
                )
        );
    }

    public record ExtractionResult(ExtractedInvoiceDto dto, String rawJson) {}
}