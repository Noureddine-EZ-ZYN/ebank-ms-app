import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { Account, CreateAccountPayload } from '../model/account.model';

@Injectable({
  providedIn: 'root',
})
export class AccountService {
  private readonly http = inject(HttpClient);
  private readonly gatewayUrl = 'http://localhost:9999/EBANK-SERVICE';

  getAccounts(): Observable<Account[]> {
    return this.http.get<Account[]>(`${this.gatewayUrl}/accounts`);
  }

  createAccount(payload: CreateAccountPayload): Observable<Account> {
    return this.http.post<Account>(`${this.gatewayUrl}/account`, payload);
  }
}
