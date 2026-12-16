# Questions & Assumptions — City Council Invoice Verification Tool

## Questions I Would Ask the Council Before Production Rollout

1. **Data Privacy & UK GDPR Compliance:** Can supplier invoices (which may contain bank details or sole-trader personal data) be sent to a third-party cloud LLM API, or does the council require a paid zero-data-retention (ZDR) enterprise tier / UK-region hosting?
2. **Purchase Order (PO) & ERP Integration:** Which payment/ERP system does the council use (e.g., SAP, Oracle, Civica, Agresso/Unit4), and is there an API or nightly CSV feed of valid PO numbers and approved suppliers for automated 3-way matching?
3. **Approval Thresholds & Segregation of Duties:** What are the exact monetary thresholds requiring secondary manager sign-off, and should the system enforce role-based access control (Clerk vs. Approver) via council SSO (Azure AD / Entra ID)?
4. **Duplicate Payment Scope:** Should duplicate detection check only invoices uploaded to this tool, or also query historical paid invoices already sitting in the council's ERP?
5. **Retention & Audit Policy:** Public-sector financial records typically require 6–7 years of retention. Should original PDFs/scans be stored in encrypted object storage (e.g., S3/Azure Blob) alongside the audit log?
6. **Credit Notes & Partial Invoices:** How does the accounts team currently handle negative-amount credit notes, part-deliveries against a single PO, and foreign-currency invoices?

---

## Assumptions Made for This Build

| Area | Assumption |
| :--- | :--- |
| **AI Privacy** | Used the Gemini 2.5 Flash free tier for this prototype; assumed production would switch to a paid ZDR enterprise endpoint with no code changes beyond the API key/endpoint. |
| **Currency & Tax** | Defaulted currency to `GBP` when not explicitly printed on the invoice; allowed a `±0.01` rounding tolerance on line-item and VAT arithmetic. |
| **Approval Threshold** | Assumed a single-clerk threshold of `£5,000.00` (`council.approval.threshold`), flagging anything above it as `NEEDS_REVIEW` for secondary sign-off. |
| **Stale Invoices** | Assumed invoices older than `90 days` (`council.invoice.max-age-days`) require human review before payment. |
| **Duplicate Prevention** | Assumed 3-tier duplicate detection (SHA-256 file hash, normalized `vendor + invoiceNumber`, and fuzzy `vendor + total + date ±3 days`) covers both exact re-uploads and re-scanned copies with OCR typos. |
| **ERP Handoff** | Assumed a one-click CSV export of `APPROVED` invoices is sufficient for this prototype in place of a live ERP API integration. |
| **Authentication** | Omitted SSO/RBAC for the demo and recorded a default `Accounts Clerk` actor in the audit log. |
