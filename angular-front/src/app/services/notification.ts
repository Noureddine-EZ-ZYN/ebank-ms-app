import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { CreditNotification, UnreadCountResponse } from '../model/notification.model';

@Injectable({
  providedIn: 'root',
})
export class NotificationApiService {
  private readonly http = inject(HttpClient);
  private readonly gatewayUrl = 'http://localhost:9999/NOTIFICATION-SERVICE';

  getCustomerNotifications(customerId: number): Observable<CreditNotification[]> {
    return this.http.get<CreditNotification[]>(
      `${this.gatewayUrl}/notifications/customer/${customerId}`
    );
  }

  getAdvisorNotifications(): Observable<CreditNotification[]> {
    return this.http.get<CreditNotification[]>(`${this.gatewayUrl}/notifications`);
  }

  getUnreadCount(customerId: number): Observable<UnreadCountResponse> {
    return this.http.get<UnreadCountResponse>(
      `${this.gatewayUrl}/notifications/customer/${customerId}/unread-count`
    );
  }

  markAsRead(notificationId: string): Observable<CreditNotification> {
    return this.http.put<CreditNotification>(
      `${this.gatewayUrl}/notifications/${notificationId}/read`,
      {}
    );
  }

  markAllAsRead(customerId: number): Observable<void> {
    return this.http.put<void>(
      `${this.gatewayUrl}/notifications/customer/${customerId}/read-all`,
      {}
    );
  }

  markAllAdvisorNotificationsAsRead(): Observable<void> {
    return this.http.put<void>(`${this.gatewayUrl}/notifications/read-all`, {});
  }
}
