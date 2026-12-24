import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  CreateCreditRequestPayload,
  CreditRequest,
  CreditStatus,
  Customer,
} from '../model/credit.model';

@Injectable({
  providedIn: 'root',
})
export class CreditService {
  private readonly http = inject(HttpClient);
  private readonly gatewayUrl = 'http://localhost:9999';

  getCustomers(): Observable<Customer[]> {
    return this.http.get<Customer[]>(`${this.gatewayUrl}/CUSTOMER-SERVICE/customers`);
  }

  getAllCreditRequests(status?: CreditStatus): Observable<CreditRequest[]> {
    let params = new HttpParams();
    if (status) {
      params = params.set('status', status);
    }
    return this.http.get<CreditRequest[]>(`${this.gatewayUrl}/credits`, { params });
  }

  getCustomerCreditRequests(customerId: number): Observable<CreditRequest[]> {
    return this.http.get<CreditRequest[]>(`${this.gatewayUrl}/credits/customer/${customerId}`);
  }

  createCreditRequest(payload: CreateCreditRequestPayload): Observable<CreditRequest> {
    return this.http.post<CreditRequest>(`${this.gatewayUrl}/credits`, payload, {
      headers: { 'X-Source-Channel': 'ANGULAR' },
    });
  }

  acceptCreditRequest(id: string, comment?: string): Observable<CreditRequest> {
    return this.http.put<CreditRequest>(`${this.gatewayUrl}/credits/${id}/accept`, {
      comment: comment?.trim() || null,
    });
  }

  rejectCreditRequest(id: string, comment?: string): Observable<CreditRequest> {
    return this.http.put<CreditRequest>(`${this.gatewayUrl}/credits/${id}/reject`, {
      comment: comment?.trim() || null,
    });
  }
}
