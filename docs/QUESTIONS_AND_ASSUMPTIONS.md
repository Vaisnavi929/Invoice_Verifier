## Questions I asked (and the answers), and questions I'd still ask

Since I didn't have a real council team to talk to while building this, I split my questions into things I decided while coding and simple, practical questions I would ask the accounts team before they use this daily.

### Questions I answered while building
* **Should the AI decide whether an invoice gets paid?**
  No. AI can misread blurry numbers, so I used it only to read the PDF/image and fill out the form. All the actual math checks, date checks, and duplicate checks are written in plain Java code so the rules stay predictable.
* **How do we stop the same invoice from being paid twice?**
  Checking only the filename isn't enough because someone might rename a file or scan it again. So I added three checks in the code:
  1. Checking if the exact same file was already uploaded (`SHA-256` file hash).
  2. Checking if the same **Vendor + Invoice Number** is already in the database.
  3. Warning if the same vendor has another invoice for the exact same total within **3 days** (in case of a small typo in the invoice number).
* **What if the AI reads a field wrong on a messy scan?**
  A clerk shouldn't have to start over. I put the original PDF/image on the left with zoom buttons and the editable form on the right so they can fix any wrong number, click **Save & Re-Verify**, and keep a record of what changed in the Audit Trail.

### Questions I'd still ask the council team before going live
* **Privacy & using an external AI API:** Supplier invoices have vendor names, addresses, and sometimes bank details on them. Is the council okay with sending those files to a cloud AI API, or do we need a private/paid account where data isn't stored?
* **Checking Purchase Order (PO) numbers:** Right now my app only checks if a PO number is written on the invoice. How does the council store its approved POs—could we upload a weekly CSV or connect to a database table to check if a PO number is actually valid?
* **Who can approve large amounts or overrides?** Right now anyone opening the app can click **Approve** or **Override & Approve**. Above what amount does a senior manager need to sign off, and should we add separate logins for a normal clerk vs. a manager?
* **Invoices already paid before this app existed:** My app catches duplicates among newly uploaded invoices, but what about invoices the council already paid last month? Can we import a list of past paid invoice numbers so they don't get paid again?
* **Saving the original PDFs:** Right now the PDF preview works while the browser session is open, while the extracted numbers stay in the database. How long does the council need to keep the original PDF files, and should we save them in a shared folder or cloud drive?
* **Handling non-PO bills and credit notes:** Some regular bills (like utilities) might not have a PO number, and suppliers sometimes send credit notes or refunds. Should those always be blocked for a manager, or handled in a separate tab?

---

## Assumptions I made

* **Currency & tax math:** I assumed invoices are normally in `GBP` (and defaulted to `GBP` if no currency symbol is written), so any `USD` or `EUR` invoice gets a warning to double-check. I also allowed a `±0.01` rounding difference on line-item and tax math, and flagged tax above `30%` of the subtotal in case a decimal point was misread.
* **Single-clerk limit (`£5,000`):** I assumed one clerk can approve invoices up to `£5,000.00` on their own, and anything higher gets marked `NEEDS_REVIEW` for a second check.
* **Old invoices (`90 days`):** I assumed any invoice dated more than `90 days` ago should be flagged as stale so a clerk checks that it wasn't already paid earlier.
* **Cancelled or already-paid bills:** I assumed any document stamped `CANCELLED`, `VOID`, `REFUNDED`, or `PAID` should be `BLOCKED` automatically so it doesn't get paid by mistake.
* **Sending approved invoices to the payment system:** Since I didn't have a real council payment system to connect to, I assumed a one-click **Export CSV** button for all `APPROVED` invoices is a clean way for the team to download and upload them into their finance software.
* **No login screen for the demo:** I skipped building a login page and used a default `Accounts Clerk` name in the Audit Trail so anyone reviewing this project can test uploading, editing, and approving right away.