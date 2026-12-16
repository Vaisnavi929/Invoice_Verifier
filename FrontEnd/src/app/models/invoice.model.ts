export type InvoiceStatus = 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED';
export type RiskLevel = 'SAFE_TO_APPROVE' | 'NEEDS_REVIEW' | 'BLOCKED' | 'OVERRIDDEN';

export interface InvoiceLineItem {
  id?: number;
  description: string;
  quantity: number | null;
  unitPrice: number | null;
  lineTotal: number | null;
}

export interface ValidationFlag {
  id?: number;
  code: string;
  severity: 'BLOCKING' | 'WARNING' | 'INFO';
  message: string;
}

export interface Invoice {
  id: number;
  fileName: string;
  fileHash: string;
  mimeType: string;
  vendorName: string | null;
  invoiceNumber: string | null;
  poNumber: string | null;
  invoiceDate: string | null;
  dueDate: string | null;
  currency: string;
  subtotal: number | null;
  taxAmount: number | null;
  totalAmount: number | null;
  aiConfidenceScore: number | null;
  scanQualityNotes: string | null;
  status: InvoiceStatus;
  riskLevel: RiskLevel;
  createdAt: string;
  updatedAt: string;
  lineItems: InvoiceLineItem[];
  flags: ValidationFlag[];
}

export interface AuditLog {
  id: number;
  invoiceId: number;
  action: string;
  fieldName: string | null;
  oldValue: string | null;
  newValue: string | null;
  performedBy: string;
  createdAt: string;
}
