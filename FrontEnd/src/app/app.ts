import { Component, computed, OnInit, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { InvoiceService } from './services/invoice.service';
import { AuditLog, Invoice } from './models/invoice.model';

interface PreviewEntry {
  rawUrl: string;
  safeUrl: SafeResourceUrl;
  isPdf: boolean;
}

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './app.html',
  styleUrl: './app.scss'
})
export class App implements OnInit {
  invoices = signal<Invoice[]>([]);
  selectedInvoice = signal<Invoice | null>(null);
  auditLogs = signal<AuditLog[]>([]);
  isUploading = signal(false);
  isSaving = signal(false);
  hasUnsavedChanges = signal(false);
  isDraggingOver = signal(false);
  zoomLevel = signal(100);
  queueFilter = signal<'ALL' | 'ACTION_NEEDED' | 'BLOCKED' | 'APPROVED'>('ALL');
  searchQuery = signal('');
  errorMessage = signal<string | null>(null);
  clerkName = 'Accounts Clerk';

  private previewUrls = new Map<number, PreviewEntry>();
  editForm: any = null;

  filteredInvoices = computed(() => {
    const filter = this.queueFilter();
    const query = this.searchQuery().trim().toLowerCase();

    return this.invoices().filter((inv) => {
      const matchesFilter =
        filter === 'ALL' ||
        (filter === 'ACTION_NEEDED' && inv.status === 'PENDING_REVIEW') ||
        (filter === 'BLOCKED' && inv.riskLevel === 'BLOCKED') ||
        (filter === 'APPROVED' && inv.status === 'APPROVED');

      const matchesSearch =
        !query ||
        (inv.vendorName ?? '').toLowerCase().includes(query) ||
        (inv.invoiceNumber ?? '').toLowerCase().includes(query) ||
        inv.fileName.toLowerCase().includes(query);

      return matchesFilter && matchesSearch;
    });
  });

  constructor(
    private invoiceService: InvoiceService,
    private sanitizer: DomSanitizer
  ) {}

  ngOnInit(): void {
    this.loadInvoices();
  }

  loadInvoices(): void {
    this.invoiceService.listInvoices().subscribe({
      next: (data) => {
        this.invoices.set(data);
        if (data.length > 0 && !this.selectedInvoice()) {
          this.selectInvoice(data[0]);
        }
      },
      error: () => this.errorMessage.set('Could not connect to backend API at /api/invoices.')
    });
  }

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    if (!input.files || input.files.length === 0) return;
    const file = input.files[0];
    this.uploadFile(file);
    input.value = '';
  }

  onDragOver(event: DragEvent): void {
    event.preventDefault();
    this.isDraggingOver.set(true);
  }

  onDragLeave(event: DragEvent): void {
    event.preventDefault();
    this.isDraggingOver.set(false);
  }

  onDrop(event: DragEvent): void {
    event.preventDefault();
    this.isDraggingOver.set(false);
    const file = event.dataTransfer?.files?.[0];
    if (file) {
      this.uploadFile(file);
    }
  }

  uploadFile(file: File): void {
    this.isUploading.set(true);
    this.errorMessage.set(null);

    const rawUrl = URL.createObjectURL(file);
    const isPdf = file.type === 'application/pdf' || file.name.toLowerCase().endsWith('.pdf');
    // Hide native browser PDF chrome toolbar so our custom zoom/scroll viewport stays clean
    const viewerUrl = isPdf ? `${rawUrl}#toolbar=0&navpanes=0&scrollbar=0` : rawUrl;
    const safeUrl = this.sanitizer.bypassSecurityTrustResourceUrl(viewerUrl);

    this.invoiceService.uploadInvoice(file).subscribe({
      next: (created) => {
        this.previewUrls.set(created.id, { rawUrl, safeUrl, isPdf });
        this.invoices.update((list) => [created, ...list]);
        this.selectInvoice(created);
        this.isUploading.set(false);
      },
      error: (err) => {
        this.errorMessage.set(err?.error?.message || 'Upload or AI extraction failed. Check GEMINI_API_KEY and backend logs.');
        this.isUploading.set(false);
      }
    });
  }

  selectInvoice(invoice: Invoice): void {
    this.selectedInvoice.set(invoice);
    this.hasUnsavedChanges.set(false);
    this.editForm = {
      vendorName: invoice.vendorName ?? '',
      invoiceNumber: invoice.invoiceNumber ?? '',
      poNumber: invoice.poNumber ?? '',
      invoiceDate: invoice.invoiceDate ?? '',
      dueDate: invoice.dueDate ?? '',
      currency: invoice.currency ?? 'GBP',
      subtotal: invoice.subtotal,
      taxAmount: invoice.taxAmount,
      totalAmount: invoice.totalAmount,
      lineItems: invoice.lineItems.map((li) => ({ ...li }))
    };
    this.loadAuditLogs(invoice.id);
  }

  markDirty(): void {
    this.hasUnsavedChanges.set(true);
  }

  loadAuditLogs(invoiceId: number): void {
    this.invoiceService.getAuditLogs(invoiceId).subscribe({
      next: (logs) => this.auditLogs.set(logs),
      error: () => this.auditLogs.set([])
    });
  }

  addLineItem(): void {
    this.editForm.lineItems.push({
      description: '',
      quantity: 1,
      unitPrice: 0,
      lineTotal: 0
    });
    this.markDirty();
  }

  removeLineItem(index: number): void {
    this.editForm.lineItems.splice(index, 1);
    this.markDirty();
  }

  recalculateFromLines(): void {
    if (!this.editForm) return;
    const sum = this.editForm.lineItems.reduce(
      (acc: number, item: any) => acc + (Number(item.lineTotal) || 0),
      0
    );
    const roundedSub = Math.round(sum * 100) / 100;
    const tax = Number(this.editForm.taxAmount) || 0;
    this.editForm.subtotal = roundedSub;
    this.editForm.totalAmount = Math.round((roundedSub + tax) * 100) / 100;
    this.markDirty();
  }

  getLineItemsSum(): number {
    if (!this.editForm?.lineItems) return 0;
    const sum = this.editForm.lineItems.reduce(
      (acc: number, item: any) => acc + (Number(item.lineTotal) || 0),
      0
    );
    return Math.round(sum * 100) / 100;
  }

  getExpectedTotal(): number {
    if (!this.editForm) return 0;
    const sub = Number(this.editForm.subtotal) || 0;
    const tax = Number(this.editForm.taxAmount) || 0;
    return Math.round((sub + tax) * 100) / 100;
  }

  isMathBalanced(): boolean {
    if (!this.editForm) return true;
    const total = Number(this.editForm.totalAmount) || 0;
    return Math.abs(this.getExpectedTotal() - total) <= 0.01;
  }

  isLineRowValid(item: any): boolean | null {
    if (item.quantity == null || item.unitPrice == null || item.lineTotal == null) return null;
    const expected = Math.round(Number(item.quantity) * Number(item.unitPrice) * 100) / 100;
    return Math.abs(expected - Number(item.lineTotal)) <= 0.01;
  }

  saveAndReverify(onComplete?: (updated: Invoice) => void): void {
    const current = this.selectedInvoice();
    if (!current || !this.editForm) return;

    this.isSaving.set(true);
    this.errorMessage.set(null);
    const payload = {
      ...this.editForm,
      invoiceDate: this.editForm.invoiceDate || null,
      dueDate: this.editForm.dueDate || null,
      clerkName: this.clerkName
    };

    this.invoiceService.updateInvoice(current.id, payload).subscribe({
      next: (updated) => {
        this.replaceInList(updated);
        this.selectInvoice(updated);
        this.isSaving.set(false);
        if (onComplete) {
          onComplete(updated);
        }
      },
      error: () => {
        this.errorMessage.set('Failed to save changes.');
        this.isSaving.set(false);
      }
    });
  }

  approve(forceApprove = false): void {
    const current = this.selectedInvoice();
    if (!current) return;

    if (this.hasUnsavedChanges()) {
      this.saveAndReverify((updated) => {
        if (updated.riskLevel === 'BLOCKED' && !forceApprove) {
          this.errorMessage.set('Saved edits, but blocking flags remain. Review flags or click Override & Approve.');
          return;
        }
        this.executeApprove(updated.id, forceApprove);
      });
      return;
    }

    this.executeApprove(current.id, forceApprove);
  }

  private executeApprove(id: number, forceApprove: boolean): void {
    this.invoiceService.approveInvoice(id, this.clerkName, forceApprove).subscribe({
      next: (updated) => {
        this.replaceInList(updated);
        this.selectInvoice(updated);
      },
      error: (err) => {
        this.errorMessage.set(err?.error?.message || 'Approval failed.');
      }
    });
  }

  reject(): void {
    const current = this.selectedInvoice();
    if (!current) return;
    this.invoiceService.rejectInvoice(current.id, this.clerkName).subscribe({
      next: (updated) => {
        this.replaceInList(updated);
        this.selectInvoice(updated);
      }
    });
  }

  // CSS-based Zoom Controls (works reliably on both PDFs and images)
  zoomIn(): void {
    this.zoomLevel.update((z) => Math.min(225, z + 25));
  }

  zoomOut(): void {
    this.zoomLevel.update((z) => Math.max(50, z - 25));
  }

  resetZoom(): void {
    this.zoomLevel.set(100);
  }

  openPreviewInNewTab(): void {
    const current = this.selectedInvoice();
    if (!current) return;
    const entry = this.previewUrls.get(current.id);
    if (entry) {
      window.open(entry.rawUrl, '_blank');
    }
  }

  getPreview(invoiceId: number): PreviewEntry | null {
    return this.previewUrls.get(invoiceId) ?? null;
  }

  exportApprovedCsv(): void {
    window.open(this.invoiceService.getExportCsvUrl(), '_blank');
  }

  private replaceInList(updated: Invoice): void {
    this.invoices.update((list) => list.map((inv) => (inv.id === updated.id ? updated : inv)));
  }

  countByRisk(risk: string): number {
    return this.invoices().filter((i) => i.riskLevel === risk).length;
  }

  countApproved(): number {
    return this.invoices().filter((i) => i.status === 'APPROVED').length;
  }
}
