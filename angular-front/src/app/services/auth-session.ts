import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { Customer } from '../model/credit.model';

const STORAGE_KEY = 'ebank_authenticated_customer';

@Injectable({
  providedIn: 'root',
})
export class AuthSessionService {
  private readonly http = inject(HttpClient);
  private readonly gatewayUrl = 'http://localhost:9999';

  readonly currentCustomer = signal<Customer | null>(this.loadStoredCustomer());
  readonly isAuthenticated = computed(() => this.currentCustomer() !== null);

  getCustomers(): Observable<Customer[]> {
    return this.http.get<Customer[]>(`${this.gatewayUrl}/CUSTOMER-SERVICE/customers`);
  }

  createCustomer(payload: { name: string; email: string }): Observable<Customer> {
    return this.http.post<Customer>(`${this.gatewayUrl}/CUSTOMER-SERVICE/customer`, payload);
  }

  login(customer: Customer): void {
    this.currentCustomer.set(customer);
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(customer));
    } catch {
      // Ignore storage errors in restricted contexts
    }
  }

  logout(): void {
    this.currentCustomer.set(null);
    try {
      localStorage.removeItem(STORAGE_KEY);
    } catch {
      // Ignore storage errors in restricted contexts
    }
  }

  private loadStoredCustomer(): Customer | null {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) return null;
      const parsed = JSON.parse(raw) as Customer;
      if (parsed && typeof parsed.id === 'number' && typeof parsed.name === 'string') {
        return parsed;
      }
      return null;
    } catch {
      return null;
    }
  }
}
