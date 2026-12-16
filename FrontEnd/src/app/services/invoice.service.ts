import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { AuditLog, Invoice } from '../models/invoice.model';

@Injectable({
  providedIn: 'root'
})
export class InvoiceService {
  private readonly apiUrl = '/api/invoices';

  constructor(private http: HttpClient) {}

  listInvoices(): Observable<Invoice[]> {
    return this.http.get<Invoice[]>(this.apiUrl);
  }

  uploadInvoice(file: File): Observable<Invoice> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<Invoice>(`${this.apiUrl}/upload`, formData);
  }

  updateInvoice(id: number, payload: any): Observable<Invoice> {
    return this.http.put<Invoice>(`${this.apiUrl}/${id}`, payload);
  }

  approveInvoice(id: number, clerkName = 'Accounts Clerk', forceApprove = false): Observable<Invoice> {
    return this.http.post<Invoice>(
      `${this.apiUrl}/${id}/approve?clerkName=${encodeURIComponent(clerkName)}&forceApprove=${forceApprove}`,
      {}
    );
  }

  rejectInvoice(id: number, clerkName = 'Accounts Clerk'): Observable<Invoice> {
    return this.http.post<Invoice>(
      `${this.apiUrl}/${id}/reject?clerkName=${encodeURIComponent(clerkName)}`,
      {}
    );
  }

  getAuditLogs(id: number): Observable<AuditLog[]> {
    return this.http.get<AuditLog[]>(`${this.apiUrl}/${id}/audit`);
  }

  getExportCsvUrl(): string {
    return `${this.apiUrl}/export/csv`;
  }
}
