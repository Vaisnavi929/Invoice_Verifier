# City Council â€” Supplier Invoice Verification Tool

A full-stack web application that helps accounts-payable clerks extract structured data from supplier PDFs and scanned invoices using AI, then verifies every invoice with deterministic Java rules before payment approval.

## Tech Stack
- **Backend:** Java 17, Spring Boot 4.2, Spring Data JPA, Flyway, Apache PDFBox, H2 (local) / PostgreSQL (production)
- **AI Extraction:** Gemini 2.5 Flash (`responseMimeType: application/json` with strict `responseSchema`)
- **Frontend:** Angular, Tailwind CSS, side-by-side document preview

## Key Design Choices
1. **AI Extracts, Deterministic Java Verifies:** The LLM never decides whether an invoice is safe to pay. All arithmetic (`BigDecimal` with `Â±0.01` tolerance), date checks, policy thresholds, and duplicate-payment checks run deterministically in `InvoiceVerificationService`.
2. **3-Tier Duplicate Payment Prevention:**
   - **Exact file match:** `SHA-256` hash of uploaded bytes (`BLOCKING`).
   - **Logical match:** Normalized `vendorName + invoiceNumber` (`BLOCKING`).
   - **Fuzzy match:** Same normalized vendor, same total, and invoice date within Â±3 days (`WARNING`) to catch re-scanned copies with OCR typos.
3. **Human-in-the-Loop & Audit Trail:** Clerks review the original PDF/scan side-by-side, edit any misread field, re-run verification, and every change is persisted in `audit_logs`.

## Local Setup

### Backend
1. Set your Gemini API key as an environment variable:
   ```powershell
   $env:GEMINI_API_KEY=your_api_key_here
