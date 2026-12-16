# City Council Invoice Verification Tool: Vaishnavi

## The problem, in my words
The city council's accounts team gets hundreds of supplier invoices every week as PDFs and scanned images. Right now, staff have to open each file, read the numbers, and type everything into the payment system by hand. Because there are so many invoices, typing mistakes happen, and last month the same invoice got paid twice.

The team needs a straightforward web tool where a clerk can upload an invoice, let AI pull out the main details (vendor name, invoice number, PO number, dates, line items, and totals), and immediately see whether the invoice is safe to approve or needs a closer human check before anyone pays it.

---

## Questions I asked (and the answers), and questions I'd still ask

Since I didn't have a real council team to talk to while building this, I split my questions into things I decided while coding and practical questions I would ask the accounts team before they use this daily.

### Questions I answered while building
* **Should the AI decide whether an invoice gets paid?**
  No. AI can misread blurry digits on a scan, so I used it only to read the PDF or image and fill out the form. All the actual math checks, date checks, and duplicate checks are written in plain Java code so the rules stay predictable and easy to audit.
* **How do we stop the same invoice from being paid twice?**
  Checking only the filename isn't enough because someone might rename a file or scan it again. I added three checks in the backend:
  1. Checking if the exact same file was already uploaded (`SHA-256` file hash).
  2. Checking if the same **Vendor + Invoice Number** already exists in the database.
  3. Warning if the same vendor has another invoice for the exact same total within **3 days** (in case of a small typo in the invoice number).
* **What if the AI reads a field wrong on a messy scan?**
  A clerk shouldn't have to start over. I placed the original PDF or image on the left with zoom controls and the editable form on the right so they can fix any wrong value, click **Save & Re-Verify**, and keep a record of what changed in the Audit Trail.

### Questions I'd still ask the council team before going live
* **Privacy & using an external AI API:** Supplier invoices contain vendor names, addresses, and sometimes bank details. Is the council comfortable sending those files to a standard cloud AI API, or do we need a paid/private account where uploaded data is not retained?
* **Checking Purchase Order (PO) numbers:** Right now my app checks whether a PO number is written on the invoice. How does the council store its approved POs—could we upload a weekly CSV or connect to a database table to check if a PO number is valid and still has budget left?
* **Who can approve large amounts or overrides?** Right now anyone opening the app can click **Approve** or **Override & Approve**. Above what amount does a senior manager need to sign off, and should we add separate logins for a normal clerk versus a manager?
* **Invoices already paid before this app existed:** My app catches duplicates among newly uploaded invoices, but what about invoices the council already paid last month? Can we import a list of past paid invoice numbers so they don't get paid again?
* **Saving the original PDFs:** Right now the PDF preview works while the browser session is open, while the extracted fields stay in the database. How long does the council need to keep the original PDF files, and should we save them in a shared folder or cloud storage?
* **Handling non-PO bills and credit notes:** Some recurring bills (like utilities) might not have a PO number, and suppliers sometimes send credit notes or refunds. Should those be blocked for a manager by default, or handled in a separate workflow?

---

## Assumptions I made

* **Currency & tax math:** I assumed invoices are normally in `GBP` (and defaulted to `GBP` if no currency symbol is written), so any `USD` or `EUR` invoice gets a warning to double-check. I also allowed a `±0.01` rounding difference on line-item and tax math, and flagged tax above `30%` of the subtotal in case a decimal point was misread.
* **Single-clerk limit (`£5,000`):** I assumed one clerk can approve invoices up to `£5,000.00` on their own, and anything higher gets marked `NEEDS_REVIEW` for a second check.
* **Old invoices (`90 days`):** I assumed any invoice dated more than `90 days` ago should be flagged as stale so a clerk checks that it wasn't already paid earlier.
* **Cancelled or already-paid bills:** I assumed any document stamped `CANCELLED`, `VOID`, `REFUNDED`, or `PAID` should be `BLOCKED` automatically so it doesn't get paid by mistake.
* **Sending approved invoices to the payment system:** Since I didn't have a real council payment system to connect to, I assumed a one-click **Export CSV** button for all `APPROVED` invoices is a clean way for the team to download and import them into their finance software.
* **No login screen for the demo:** I skipped building a login page and used a default `Accounts Clerk` name in the Audit Trail so anyone reviewing this project can test uploading, editing, and approving right away.

---

## What I built and how to run it

I built a full-stack web application using **Java 17 + Spring Boot 4.2** for the backend, **Angular + Tailwind CSS** for the frontend, and **Gemini 3.5 Flash-Lite** for reading PDFs and scanned images.

### Repository Structure
```text
invoice-verifier/
├── Backend/          # Java 17 + Spring Boot 4.2 REST API, Flyway migrations & verification engine
├── FrontEnd/         # Angular + Tailwind CSS 3-pane clerk review workbench
├── docs/
│   ├── QUESTIONS_AND_ASSUMPTIONS.md
│   └── VERIFICATION_LOG.md
├── .env.example      # Environment variable template
└── README.md
```

### Key Design Choices
* **AI Extracts, Deterministic Java Decides:** Gemini extracts fields into a strict JSON schema (`ExtractedInvoiceDto`) along with a confidence score and scan-quality note. `InvoiceVerificationService` then runs deterministic `BigDecimal` math checks, date checks, watermark/receipt checks, and 3-tier duplicate checks.
* **3-Pane Clerk Workbench:**
  * **Left pane:** Searchable invoice queue with quick filters (`All`, `Pending`, `Blocked`, `Approved`).
  * **Center pane:** Original PDF or image viewer with CSS-scaled zoom buttons (`−`, `+`, `100%`, and `Open ↗`) so clerks can read small print side-by-side.
  * **Right pane:** Verification verdict banner, editable fields with a live math balance bar, line-item editor, audit trail, and `Approve` / `Override & Approve` / `Reject` buttons.
* **Audit Logging:** Every uploaded invoice, field edit, status change, and block override is saved to the `audit_logs` table with old/new values.

### Known Limits
* **Session-Scoped Document Previews:** Uploaded PDFs and images are rendered using browser session memory (`ObjectURL`), so refreshing the page clears the visual preview while keeping extracted records and file hashes in the database.
* **No Live PO Master Lookup:** PO numbers are checked for presence rather than looked up against a live council ERP table or remaining PO budget.
* **Single-Role Prototype:** Any user can click **Override & Approve** on a blocked invoice; a production deployment should restrict overrides and high-value approvals to finance managers.
* **In-Memory Local Database:** Local development defaults to an in-memory H2 database (in PostgreSQL compatibility mode), so records reset when the backend restarts unless `DATABASE_URL` points to PostgreSQL.

### How to Run Locally

#### Prerequisites
* **Java 17+** (Maven wrapper is included in `Backend/`)
* **Node.js 20+** and **npm**
* A **Gemini API key** from [Google AI Studio](https://aistudio.google.com/apikey)

#### 1. Configure Environment Variables
In the project root folder (`invoice-verifier/`), copy `.env.example` to `.env` and paste your API key:
```env
GEMINI_API_KEY=your_google_ai_studio_api_key_here
GEMINI_MODEL=gemini-3.5-flash-lite
GEMINI_BASE_URL=[https://generativelanguage.googleapis.com/v1beta](https://generativelanguage.googleapis.com/v1beta)

DATABASE_URL=jdbc:h2:mem:invoicedb;MODE=PostgreSQL;DB_CLOSE_DELAY=-1
DATABASE_USER=sa
DATABASE_PASSWORD=

COUNCIL_APPROVAL_THRESHOLD=5000.00
COUNCIL_INVOICE_MAX_AGE_DAYS=90
COUNCIL_MIN_AI_CONFIDENCE=0.85

CORS_ALLOWED_ORIGINS=http://localhost:4200
```

#### 2. Start the Spring Boot Backend
```powershell
cd Backend
./mvnw spring-boot:run
```
* Runs on `http://localhost:8080` and automatically applies Flyway database migrations (`V1__init_schema.sql`) on startup.
* H2 database console is available at `http://localhost:8080/h2-console` (JDBC URL: `jdbc:h2:mem:invoicedb`).

#### 3. Start the Angular Frontend
Open a second terminal:
```powershell
cd FrontEnd
npm install
npx ng serve --proxy-config proxy.conf.json
```
* Open `http://localhost:4200` in your browser (`proxy.conf.json` forwards `/api/*` requests to `http://localhost:8080`).

---

## How I checked it works

I tested the app end-to-end using sample supplier PDFs and modified edge cases, comparing extracted values side-by-side against the original documents and database audit logs (see [`docs/VERIFICATION_LOG.md`](docs/VERIFICATION_LOG.md) for the full table):

1. **Standard invoice with a discount line item (`1 (1).pdf` — Your Business Name, `#13594027`, `$37.50`):**
   * *Result:* Extracted both line items (`$50.00` subscription and `-$12.50` recurring discount) and reconciled the `$37.50` total accurately. Marked `NEEDS_REVIEW` because the invoice had no PO number, was in `USD` instead of `GBP`, and was dated `2018-06-23` (older than 90 days).
2. **Exact duplicate re-upload (`1 (1).pdf` uploaded a second time):**
   * *Result:* Immediately marked `BLOCKED` with `DUPLICATE_FILE_HASH` and `DUPLICATE_INVOICE_NUMBER` pointing to Invoice ID #1, helping prevent accidental double approval.
3. **Invoice with `CANCELLED` corner ribbon & settled transaction block (`1 (4).pdf`):**
   * *What went wrong at first:* On my first test run, the AI extracted the numbers fine and wrote `"Clean digital document"`, missing the diagonal `CANCELLED` ribbon in the top corner and the `Transactions` balance showing `$37.50` was already paid.
   * *How I fixed it:* Updated the Gemini extraction prompt and JSON schema to look for `CANCELLED`, `VOID`, `REFUNDED`, or `DRAFT` stamps and `PAID` receipts, then added blocking rules in `InvoiceVerificationService`. On re-upload, it properly blocked the document.
4. **Invoice with `REFUNDED` ribbon (`1 (3).pdf`):**
   * *Result:* Detected the `REFUNDED` ribbon in the top-right corner, noted it in `Document Scan Check`, and blocked payment.
5. **Second vendor invoice (`1 (5).pdf` — DEMO - Sliced Invoices, `#INV-3337`, `$93.50`):**
   * *Result:* Extracted vendor, invoice number, and totals accurately; tested editing fields, clicking **Save & Re-Verify**, approving the invoice, and downloading the row via **Export CSV**.
6. **Clerk editing & override workflow:**
   * *What went wrong at first:* Clicking **Save & Re-Verify** without changing numbers created false entries in the Audit Trail (`37.50 -> 37.5`) because Java's `BigDecimal.equals()` compares decimal scale, and clicking **Override & Approve** kept the red `BLOCKED` badge in the left queue.
   * *How I fixed it:* Switched amount comparison to `compareTo() == 0` and added an `OVERRIDDEN` state so both the queue badge and top counters update cleanly when a clerk overrides a block.

---

## How I used AI tools
* **Scaffolding & boilerplate:** I used AI as a coding assistant to set up the Spring Boot + Angular folder structure, Flyway SQL migration, JPA entities, and Tailwind CSS layout faster so I could spend more time on the verification rules.
* **Debugging & iteration:** When I ran into setup issues—such as `gemini-2.5-flash` returning a `404` error for new keys or Chrome's built-in PDF viewer ignoring zoom query parameters—I used AI to troubleshoot and switch to `gemini-3.5-flash-lite` and a CSS-scaled preview container.
* **Review & responsibility:** I ran every build locally, tested real edge-case PDFs in the browser, caught the missed `CANCELLED`/`REFUNDED` watermarks and audit-log formatting bugs myself, and adjusted the Java validation code until the behavior matched what an accounts clerk needs.

---

## What I'd do next with more time
* **Real Purchase Order (PO) lookup:** Add a `purchase_orders` table (or CSV uploader) so the app checks whether a PO number actually exists and has enough remaining budget, instead of only checking whether the field is filled in.
* **Persistent file storage:** Store uploaded PDFs and images in cloud storage (such as S3 or Supabase Storage) instead of browser session memory so previews remain available after refreshing the page.
* **Clerk vs. Manager login roles:** Add simple role-based access so clerks can edit and approve normal invoices, while only a manager can click **Override & Approve** on blocked or high-value invoices.
* **Automated unit tests:** Add JUnit 5 tests covering edge cases in `InvoiceVerificationService` (rounding tolerances, negative credit notes, fuzzy duplicates, and date boundaries).

---
