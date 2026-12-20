import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { TelegramBotInfo, TelegramLinkStatus } from '../model/telegram.model';

@Injectable({
  providedIn: 'root',
})
export class TelegramLinkService {
  private readonly http = inject(HttpClient);
  private readonly gatewayUrl = 'http://localhost:9999';

  getLinkStatus(customerId: number): Observable<TelegramLinkStatus> {
    return this.http.get<TelegramLinkStatus>(
      `${this.gatewayUrl}/CUSTOMER-SERVICE/telegram-links/customer/${customerId}`
    );
  }

  generateCode(customerId: number): Observable<TelegramLinkStatus> {
    return this.http.post<TelegramLinkStatus>(
      `${this.gatewayUrl}/CUSTOMER-SERVICE/telegram-links/code`,
      { customerId }
    );
  }

  linkDirectly(
    customerId: number,
    telegramChatId: number,
    telegramUsername?: string
  ): Observable<TelegramLinkStatus> {
    return this.http.post<TelegramLinkStatus>(
      `${this.gatewayUrl}/CUSTOMER-SERVICE/telegram-links/direct`,
      { customerId, telegramChatId, telegramUsername }
    );
  }

  unlink(customerId: number): Observable<void> {
    return this.http.delete<void>(
      `${this.gatewayUrl}/CUSTOMER-SERVICE/telegram-links/customer/${customerId}`
    );
  }

  getBotInfo(): Observable<TelegramBotInfo> {
    return this.http.get<TelegramBotInfo>(`${this.gatewayUrl}/EBANK-BOT/telegram/bot-info`);
  }
}
