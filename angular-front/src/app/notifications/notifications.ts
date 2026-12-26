import { CommonModule } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { CreditNotification } from '../model/notification.model';
import { AuthSessionService } from '../services/auth-session';
import { LoadingService } from '../services/loading';
import { NotificationApiService } from '../services/notification';

export type NotificationFilter = 'ALL' | 'UNREAD' | 'PENDING' | 'ACCEPTED' | 'REJECTED';

@Component({
  imports: [CommonModule],
  selector: 'app-notifications',
  styleUrl: './notifications.css',
  templateUrl: './notifications.html',
})
export class Notifications implements OnInit {
  private readonly notificationService = inject(NotificationApiService);
  public readonly authSession = inject(AuthSessionService);
  public readonly loadingService = inject(LoadingService);

  readonly selectedCustomerId = signal<number>(1);
  readonly notifications = signal<CreditNotification[]>([]);
  readonly activeFilter = signal<NotificationFilter>('ALL');
  readonly errorMessage = signal<string | null>(null);
  readonly busyId = signal<string | null>(null);
  readonly markingAll = signal<boolean>(false);

  readonly selectedCustomer = computed(() => this.authSession.currentCustomer());

  readonly unreadCount = computed(
    () => this.notifications().filter((n) => !n.read).length
  );

  readonly createdCount = computed(
    () => this.notifications().filter((n) => n.decisionStatus === 'PENDING').length
  );

  readonly acceptedCount = computed(
    () => this.notifications().filter((n) => n.decisionStatus === 'ACCEPTED').length
  );

  readonly rejectedCount = computed(
    () => this.notifications().filter((n) => n.decisionStatus === 'REJECTED').length
  );

  readonly filteredNotifications = computed(() => {
    const filter = this.activeFilter();
    const list = this.notifications();
    switch (filter) {
      case 'UNREAD':
        return list.filter((n) => !n.read);
      case 'PENDING':
        return list.filter((n) => n.decisionStatus === 'PENDING');
      case 'ACCEPTED':
        return list.filter((n) => n.decisionStatus === 'ACCEPTED');
      case 'REJECTED':
        return list.filter((n) => n.decisionStatus === 'REJECTED');
      default:
        return list;
    }
  });

  ngOnInit(): void {
    if (this.authSession.isAdvisor()) {
      // Le conseiller reçoit une notification à chaque nouvelle demande créée.
      this.loadAdvisorNotifications();
      return;
    }

    const authenticated = this.authSession.currentCustomer();
    if (authenticated) {
      this.selectedCustomerId.set(authenticated.id);
    }
    this.loadClientNotifications(this.selectedCustomerId());
  }

  refresh(): void {
    if (this.authSession.isAdvisor()) {
      this.loadAdvisorNotifications();
    } else {
      this.loadClientNotifications(this.selectedCustomerId());
    }
  }

  markAsRead(notification: CreditNotification): void {
    if (notification.read || this.busyId() === notification.id) {
      return;
    }

    this.busyId.set(notification.id);
    this.errorMessage.set(null);

    this.notificationService.markAsRead(notification.id).subscribe({
      next: (updated) => {
        this.busyId.set(null);
        this.notifications.update((items) =>
          items.map((item) => (item.id === updated.id ? updated : item))
        );
      },
      error: (err) => {
        this.busyId.set(null);
        this.errorMessage.set(
          this.extractError(err, 'Impossible de marquer la notification comme lue.')
        );
      },
    });
  }

  markAllAsRead(): void {
    if (this.unreadCount() === 0 || this.markingAll()) {
      return;
    }

    this.markingAll.set(true);
    this.errorMessage.set(null);

    const request$ = this.authSession.isAdvisor()
      ? this.notificationService.markAllAdvisorNotificationsAsRead()
      : this.notificationService.markAllAsRead(this.selectedCustomerId());

    request$.subscribe({
      next: () => {
        this.markingAll.set(false);
        const now = new Date().toISOString();
        this.notifications.update((items) =>
          items.map((item) => (item.read ? item : { ...item, read: true, readAt: now }))
        );
      },
      error: (err) => {
        this.markingAll.set(false);
        this.errorMessage.set(
          this.extractError(err, 'Impossible de marquer toutes les notifications comme lues.')
        );
      },
    });
  }

  getStatusLabel(status: string): string {
    switch (status) {
      case 'PENDING':
        return 'Créée';
      case 'ACCEPTED':
        return 'Acceptée';
      case 'REJECTED':
        return 'Refusée';
      default:
        return status;
    }
  }

  getStatusBadgeClass(status: string): string {
    switch (status) {
      case 'PENDING':
        return 'text-bg-warning';
      case 'ACCEPTED':
        return 'text-bg-success';
      case 'REJECTED':
        return 'text-bg-danger';
      default:
        return 'text-bg-secondary';
    }
  }

  getCardBorderClass(status: string): string {
    switch (status) {
      case 'PENDING':
        return 'border-warning';
      case 'ACCEPTED':
        return 'border-success';
      case 'REJECTED':
        return 'border-danger';
      default:
        return '';
    }
  }

  private loadAdvisorNotifications(): void {
    this.errorMessage.set(null);
    this.notificationService.getAdvisorNotifications().subscribe({
      next: (items) => this.notifications.set(items),
      error: (err) => {
        this.notifications.set([]);
        this.errorMessage.set(
          this.extractError(err, 'Impossible de charger les notifications des demandes de crédit.')
        );
      },
    });
  }

  private loadClientNotifications(customerId: number): void {
    this.errorMessage.set(null);
    this.notificationService.getCustomerNotifications(customerId).subscribe({
      next: (items) => this.notifications.set(items),
      error: (err) => {
        this.notifications.set([]);
        this.errorMessage.set(
          this.extractError(err, 'Impossible de charger vos notifications de crédit.')
        );
      },
    });
  }

  private extractError(err: unknown, fallback: string): string {
    const httpErr = err as { error?: { detail?: string; message?: string } | string; message?: string };
    if (httpErr?.error && typeof httpErr.error === 'object') {
      return httpErr.error.detail || httpErr.error.message || fallback;
    }
    if (typeof httpErr?.error === 'string' && httpErr.error.trim().length > 0) {
      return httpErr.error;
    }
    return httpErr?.message || fallback;
  }
}
