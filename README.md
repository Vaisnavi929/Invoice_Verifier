# City Council Invoice Verification Workbench

A full-stack accounts-payable prototype built to help council finance clerks review supplier invoices faster while catching duplicate payments, math errors, and already-paid or cancelled bills before money goes out.

* **Live Demo:** `https://invoice-verifier.onrender.com/` *(kept warm via UptimeRobot pinging `/api/health`)*
* **Test & Bug-Fix Log:** [VERIFICATION_LOG.md](./VERIFICATION_LOG.md)

---

## 1. The Problem

Council accounts-payable teams receive hundreds of supplier PDFs and scans every week and re-type them manually into a payment system. Manual entry is slow, blurry scans cause typos, and when a supplier re-sends a bill or someone re-scans a paper copy, it is easy to pay the same invoice twice.

This prototype gives clerks a **3-pane verification workbench**:
1. **Left Pane (Queue):** Incoming invoices with clear status badges (`NEEDS_REVIEW`, `FLAGGED`, `APPROVED`, `REJECTED`).
2. **Middle Pane (Document Viewer):** The original PDF or image with CSS-based zoom controls so clerks can inspect scans side-by-side.
3. **Right Pane (Verification Form & Guardrails):** Editable extracted fields, a live `Subtotal + Tax = Total` math bar, blocking/warning flags, and one-click `Save & Approve` or `Override & Approve` actions.

---

## 2. How It Works

**Core design rule: AI reads the document; deterministic Java enforces the rules.**

* **Extraction (`gemini-3.5-flash-lite` on `v1beta`):** Parses PDFs and images into strict JSON (`temperature: 0.0`, `responseMimeType: "application/json"`). Prompted to return `null` instead of guessing blurry digits and to check the entire page for visual stamps, diagonal ribbons, and payment tables.
* **Validation (Java 17 + Spring Boot):** Runs all financial and policy checks using `BigDecimal`:
  * **3-tier duplicate detection:** SHA-256 file hash (catches renamed files), normalized supplier + invoice number (catches re-scans and formatting differences like `INV-0104` vs `INV104`), and fuzzy amount/date matching.
  * **Math checks:** Verifies line-item totals against subtotal and `subtotal + tax == total` (with a `0.01` rounding tolerance).
  * **Payability checks:** Hard-blocks documents marked `CANCELLED`, `VOID`, `REFUNDED`, or `PAID` (including zero-balance payment tables).
  * **Policy checks:** Flags missing PO numbers, invoices older than 90 days, and totals over £5,000 (single-clerk limit).
* **Audit Trail:** Records uploads, extractions, field edits (using `BigDecimal.compareTo()` and blank-string normalization to prevent false diffs), overrides with reasons, and approvals.
* **Database:** H2 in `MODE=PostgreSQL` with Flyway migrations (`V1`, `V2`) so migrating to PostgreSQL only requires a datasource config change.
* **Single-Container Deployment:** One multi-stage `Dockerfile` (`node:24-alpine` → `maven:3.9-eclipse-temurin-17-alpine` → `eclipse-temurin:17-jre-alpine`) bundles the Angular build into Spring Boot's `/static` folder on Render's free tier (`-Xmx280m -Xms128m -XX:+UseSerialGC` to stay within the 512 MB RAM limit, avoiding CORS altogether).

---

## 3. Decisions Made vs. Questions for the Council

### Decisions Made for This Prototype
| Area | Prototype Decision |
| :--- | :--- |
| **AI trust boundary** | No auto-approval. Gemini only extracts; Java validates; a clerk signs off. |
| **Renamed / re-scanned duplicates** | 3-tier check: SHA-256 hash + normalized vendor/invoice # + fuzzy amount/date match. |
| **Cancelled / refunded / paid bills** | Extract `documentStatus`, `amountPaid`, `balanceDue`, and `statusEvidence`, then hard-block in Java. |
| **High-value invoices** | Hard-block invoices over £5,000 for manager sign-off (overridable with a logged reason). |
| **Edited re-uploads** | If a clerk updates vendor + invoice # to unique values, downgrade the file-hash block to a warning and auto-save on Approve. |

### Questions I Would Still Ask the Council Before Production
* **PO & Goods-Receipt Matching:** Do clerks need 2-way or 3-way matching against an existing Purchase Order database, or header-level verification only?
* **Legitimate Duplicate Exceptions:** Do any suppliers legitimately send two identical-amount invoices on the same day (e.g., recurring weekly maintenance)?
* **Approval Hierarchy:** What are the exact role-based approval tiers (e.g., Clerk ≤ £5k, Manager ≤ £25k, Director > £25k)?
* **Bank-Detail Fraud Checks:** Should extracted bank details be cross-checked against a master supplier file to flag potential bank-change fraud?
* **ERP Export & Retention:** What exact CSV/JSON/API format does the council's payment system require, and what are the UK GDPR and public-audit retention rules for stored PDFs and logs?

---

## 4. Assumptions & Known Limitations

* **Single-invoice files:** Assumes one invoice per uploaded PDF/image; multi-invoice batch scans are not split.
* **Ephemeral demo storage:** The live Render deployment uses in-memory H2, so uploaded invoices reset when the container restarts.
* **No authentication / RBAC:** Audit log actors use default clerk values; production would integrate with council SSO.
* **No live ERP integration:** Approvals update internal status rather than pushing directly to a legacy payment system.

---

## 5. Running Locally

### Prerequisites
* Java 17+, Maven 3.9+
* Node.js 24+ (required by Angular CLI)
* A Gemini API key

### Steps
1. Clone the repository:
   ```bash
   https://github.com/Vaisnavi929/Invoice_Verifier.git