import { CommonModule } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Customer } from '../model/credit.model';
import { CreditNotification } from '../model/notification.model';
import { AuthSessionService } from '../services/auth-session';
import { LoadingService } from '../services/loading';
import { NotificationApiService } from '../services/notification';

export type NotificationFilter = 'ALL' | 'UNREAD' | 'PENDING' | 'ACCEPTED' | 'REJECTED';

@Component({
  imports: [CommonModule, FormsModule],
  selector: 'app-notifications',
  styleUrl: './notifications.css',
  templateUrl: './notifications.html',
})
export class Notifications implements OnInit {
  private readonly notificationService = inject(NotificationApiService);
  public readonly authSession = inject(AuthSessionService);
  public readonly loadingService = inject(LoadingService);

  readonly customers = signal<Customer[]>([]);
  readonly selectedCustomerId = signal<number>(1);
  readonly notifications = signal<CreditNotification[]>([]);
  readonly activeFilter = signal<NotificationFilter>('ALL');
  readonly errorMessage = signal<string | null>(null);
  readonly busyId = signal<string | null>(null);
  readonly markingAll = signal<boolean>(false);

  readonly selectedCustomer = computed(
    () =>
      this.customers().find((c) => c.id === this.selectedCustomerId()) ??
      this.authSession.currentCustomer()
  );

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
    const authenticated = this.authSession.currentCustomer();
    if (authenticated) {
      this.selectedCustomerId.set(authenticated.id);
    }
    if (this.authSession.isAdvisor()) {
      this.loadCustomers();
    }
    this.loadNotifications(this.selectedCustomerId());
  }

  onCustomerChange(customerId: number | string): void {
    if (!this.authSession.isAdvisor()) return;

    const parsedId = Number(customerId);
    if (!Number.isFinite(parsedId) || parsedId <= 0) return;

    this.selectedCustomerId.set(parsedId);
    this.loadNotifications(parsedId);
  }

  refresh(): void {
    this.loadNotifications(this.selectedCustomerId());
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

    const customerId = this.selectedCustomerId();
    this.markingAll.set(true);
    this.errorMessage.set(null);

    this.notificationService.markAllAsRead(customerId).subscribe({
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

  private loadCustomers(): void {
    if (!this.authSession.isAdvisor()) {
      return;
    }
    this.authSession.getCustomers().subscribe({
      next: (list) => {
        this.customers.set(list);
        const authenticated = this.authSession.currentCustomer();
        if (authenticated && list.some((c) => c.id === authenticated.id)) {
          this.selectedCustomerId.set(authenticated.id);
        } else if (list.length > 0 && !authenticated) {
          this.selectedCustomerId.set(list[0].id);
          this.loadNotifications(list[0].id);
        }
      },
      error: () => {
        // Fallback to manual customerId / authenticated id
      },
    });
  }

  private loadNotifications(customerId: number): void {
    this.errorMessage.set(null);
    this.notificationService.getCustomerNotifications(customerId).subscribe({
      next: (items) => this.notifications.set(items),
      error: (err) => {
        this.notifications.set([]);
        this.errorMessage.set(
          this.extractError(err, 'Impossible de charger les notifications du client.')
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
