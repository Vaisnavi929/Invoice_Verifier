# Verification Log — City Council Invoice Verification Workbench

## How I Checked That It Works
To test the app end-to-end, I ran the Spring Boot backend (`http://localhost:8080`) and Angular frontend (`http://localhost:4200`) together and uploaded real sample supplier PDFs through the workbench. For every test case, I:
1. Compared the extracted fields and line items side-by-side against the original PDF using the center document preview and zoom buttons.
2. Checked whether `InvoiceVerificationService` triggered the right `BLOCKING` or `WARNING` flags and calculated the math accurately.
3. Tested editing fields, clicking **Save & Re-Verify**, overriding/approving invoices, checking the **Audit Trail**, and downloading the **Export CSV** file.

---

## Test Cases & Results

| # | Test File / Scenario | Document Details | Expected Verdict | Actual Output & What the Tool Got Wrong | How I Checked & Fixed It |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `1 (1).pdf` (Standard invoice with discount line item) | **Vendor:** Your Business Name<br>**Inv #:** `13594027`<br>**Date:** `2018-06-23`<br>**Items:** `$50.00` + `-$12.50` discount = `$37.50` (USD, no PO) | `NEEDS_REVIEW` | AI extracted all fields, the negative `-$12.50` discount row, and the `$37.50` total accurately (95% confidence). Flagged `MISSING_PO_NUMBER`, `FOREIGN_CURRENCY` (`USD`), and `STALE_INVOICE` (> 90 days old). | Verified every number side-by-side in the split viewer and checked that the live math bar showed `Lines Sum: 37.50` and `✓ Balanced`. |
| 2 | Exact duplicate re-upload (`1 (1).pdf` uploaded again) | Same binary file and same `Vendor + Invoice #13594027` | `BLOCKED` | Immediately marked `BLOCKED` with `DUPLICATE_FILE_HASH` and `DUPLICATE_INVOICE_NUMBER` pointing to Invoice ID #1, and locked the normal **Approve** button. | Confirmed the duplicate warning listed the original Invoice ID and prevented accidental double approval. |
| 3 | `1 (4).pdf` (`CANCELLED` ribbon + already-paid receipt) | Same invoice layout, but with a diagonal **`CANCELLED`** ribbon in the top corner and a `Transactions` table showing `$37.50` already paid | `BLOCKED` | **What it got wrong at first:** On my first test run, the AI extracted the numbers fine and wrote `"Clean digital document"`, completely missing the `CANCELLED` ribbon and the settled payment section. | Updated the Gemini extraction prompt and schema to check for `CANCELLED`, `VOID`, `REFUNDED`, or `DRAFT` stamps and `PAID` receipts, then added blocking rules in `InvoiceVerificationService`. On re-upload, it properly blocked the invoice. |
| 4 | `1 (3).pdf` (`REFUNDED` ribbon) | Invoice with a blue **`REFUNDED`** banner in the top-right corner | `BLOCKED` | Detected the `REFUNDED` ribbon in `Document Scan Check` and blocked payment with `CANCELLED_OR_VOID_DOCUMENT` and `ALREADY_PAID_RECEIPT`. | Checked the top-right corner of the PDF using the `+` zoom button and confirmed payment was blocked. |
| 5 | `1 (5).pdf` (Second vendor invoice + approval & CSV export) | **Vendor:** DEMO - Sliced Invoices<br>**Inv #:** `INV-3337`<br>**Total:** `$93.50` | `NEEDS_REVIEW` → `APPROVED` | Extracted vendor, invoice number, and `$93.50` total accurately. Flagged `FOREIGN_CURRENCY` (`$`) at first before normalizing currency codes. \vert{} Normalized `$` → `USD` and `£` → `GBP` in code, approved the invoice, and verified the exported `approved-invoices.csv` file opened cleanly with the exact row. |
| 6 | Editing fields & overriding a blocked invoice | Changing an invoice number on a duplicate upload, and testing **Override & Approve** | `OVERRIDDEN` / `APPROVED` with clean Audit Log | **What it got wrong at first:**<br>1. Clicking **Save & Re-Verify** without changing numbers logged false edits like `37.50 -> 37.5` and `poNumber: null -> `.<br>2. Clicking **Override & Approve** changed status to `APPROVED`, but the left queue still showed a red `BLOCKED` badge. | 1. Fixed amount comparison using `BigDecimal.compareTo() == 0` and converted empty strings to `null` before comparing.<br>2. Added an `OVERRIDDEN` state so both the queue badge and top counters update immediately when a clerk overrides a block. |

---

## Other Issues Caught & Fixed During Testing

* **Gemini Model `404` Error:** My initial config used `gemini-2.5-flash`, which returned a `404 Not Found` error for new API keys. I updated `.env` and `GeminiProperties` to use `gemini-3.5-flash-lite`, which worked reliably with structured JSON schema output.
* **PDF Zoom Not Resizing:** Passing `#zoom=` in the `<iframe>` URL didn't resize PDFs dynamically in Chrome once loaded. I replaced it with a CSS `transform: scale(...)` viewport and custom `−`, `+`, `100%`, and `Open ↗` buttons so clerks can zoom in on small text on both PDFs and images.
* **Secret Protection Before Git Push:** Caught an API key committed in an earlier local `README.md` commit via GitHub Push Protection, scrubbed it from the commit history, moved all configuration into a `.gitignore`-protected `.env` file, and rotated the key.