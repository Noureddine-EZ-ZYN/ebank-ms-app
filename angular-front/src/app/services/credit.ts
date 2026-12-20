import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { CreateCreditRequestPayload, CreditRequest, Customer } from '../model/credit.model';

@Injectable({
  providedIn: 'root',
})
export class CreditService {
  private readonly http = inject(HttpClient);
  private readonly gatewayUrl = 'http://localhost:9999';

  getCustomers(): Observable<Customer[]> {
    return this.http.get<Customer[]>(`${this.gatewayUrl}/CUSTOMER-SERVICE/customers`);
  }

  getCustomerCreditRequests(customerId: number): Observable<CreditRequest[]> {
    return this.http.get<CreditRequest[]>(`${this.gatewayUrl}/credits/customer/${customerId}`);
  }

  createCreditRequest(payload: CreateCreditRequestPayload): Observable<CreditRequest> {
    return this.http.post<CreditRequest>(`${this.gatewayUrl}/credits`, payload);
  }
}
