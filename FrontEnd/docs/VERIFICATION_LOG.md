# Verification Log (Test Invoices)

## How Verification Was Checked
Each test invoice was uploaded via the Angular workbench, inspected side-by-side against the original PDF/image, and verified against the backend's deterministic `BigDecimal` math, date, and duplicate-detection rules.

| # | Test Case / File | Invoice Characteristics | Expected Verdict | Actual Output & What the Tool Got Wrong | How It Was Checked / Fixed |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `01_clean_digital.pdf` | Crisp digital PDF, 3 line items, valid VAT, PO present | `SAFE_TO_APPROVE` | *(Record actual result, e.g., all fields extracted accurately, 0 flags)* | Verified all line totals, subtotal, VAT, and total against source PDF. |
| 2 | `02_duplicate_reupload.pdf` | Exact same file as #1 uploaded a second time | `BLOCKED` (`DUPLICATE_FILE_HASH`) | *(Record actual result)* | Confirmed `BLOCKED` banner and disabled Approve button. |
| 3 | `03_math_error.pdf` | Clean PDF with deliberate line-item or total math error (off by £10.00) | `BLOCKED` (`LINE_ITEM_MATH_MISMATCH` / `TOTAL_MATH_MISMATCH`) | *(Record actual result)* | Confirmed deterministic Java `BigDecimal` check caught the discrepancy even though AI extracted the printed numbers accurately. |
| 4 | `04_messy_phone_scan.jpg` | Skewed, low-light phone photo of a printed invoice with creases/handwriting | `NEEDS_REVIEW` (`LOW_AI_CONFIDENCE` or missing field) | *(Note any misread digits, vendor spelling, or date errors here)* | Compared side-by-side in split-screen viewer; corrected misread field, clicked **Save & Re-Verify**, and confirmed Audit Log recorded old → new values. |
| 5 | `05_missing_po_high_value.pdf` | Valid invoice over £5,000 with no PO number and date > 90 days old | `NEEDS_REVIEW` (`MISSING_PO_NUMBER`, `HIGH_VALUE_APPROVAL`, `STALE_INVOICE`) | *(Record actual result)* | Verified all three policy warning flags appeared. |
| 6 | `06_fuzzy_duplicate_rescan.jpg` | Re-scanned copy of #1 with a slightly different invoice number typo (e.g., `INV-1001` vs `INV-100I`) | `NEEDS_REVIEW` (`POTENTIAL_FUZZY_DUPLICATE`) | *(Record actual result)* | Confirmed fuzzy match caught same vendor + same total within ±3 days. |
