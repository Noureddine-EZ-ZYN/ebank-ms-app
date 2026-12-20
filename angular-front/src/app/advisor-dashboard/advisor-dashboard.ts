import { CommonModule } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CreditRequest, CreditStatus, Customer } from '../model/credit.model';
import { CreditService } from '../services/credit';
import { LoadingService } from '../services/loading';

export type PeriodPreset = 'ALL' | 'TODAY' | 'LAST_7_DAYS' | 'LAST_30_DAYS' | 'THIS_MONTH';

const CREDIT_STATUS_LABELS: Record<CreditStatus, string> = {
  PENDING: 'En attente',
  ACCEPTED: 'Acceptée',
  REJECTED: 'Refusée',
};

const CREDIT_STATUS_BADGES: Record<CreditStatus, string> = {
  PENDING: 'text-bg-warning',
  ACCEPTED: 'text-bg-success',
  REJECTED: 'text-bg-danger',
};

const CREDIT_TYPE_LABELS: Record<string, string> = {
  PERSONAL: 'Personnel',
  MORTGAGE: 'Immobilier',
  AUTO: 'Automobile',
};

export function toLocalDateInputValue(date: Date): string {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function parseLocalDateBoundary(dateValue: string, endOfDay: boolean): number | null {
  if (!dateValue || !/^\d{4}-\d{2}-\d{2}$/.test(dateValue)) {
    return null;
  }
  const [year, month, day] = dateValue.split('-').map(Number);
  const boundary = endOfDay
    ? new Date(year, month - 1, day, 23, 59, 59, 999)
    : new Date(year, month - 1, day, 0, 0, 0, 0);
  return boundary.getTime();
}

export function computeDecisionDelayMs(request: CreditRequest): number | null {
  if (request.status === 'PENDING' || !request.decisionAt || !request.createdAt) {
    return null;
  }
  const createdMs = new Date(request.createdAt).getTime();
  const decisionMs = new Date(request.decisionAt).getTime();
  if (!Number.isFinite(createdMs) || !Number.isFinite(decisionMs) || decisionMs < createdMs) {
    return null;
  }
  return decisionMs - createdMs;
}

export function formatDurationMs(durationMs: number | null): string {
  if (durationMs === null || !Number.isFinite(durationMs) || durationMs < 0) {
    return '—';
  }
  if (durationMs === 0) {
    return '0 s';
  }
  if (durationMs < 1000) {
    return '< 1 s';
  }

  const totalSeconds = Math.round(durationMs / 1000);
  if (totalSeconds < 60) {
    return `${totalSeconds} s`;
  }

  const totalMinutes = Math.floor(totalSeconds / 60);
  const remainingSeconds = totalSeconds % 60;
  if (totalMinutes < 60) {
    return remainingSeconds > 0
      ? `${totalMinutes} min ${remainingSeconds} s`
      : `${totalMinutes} min`;
  }

  const totalHours = Math.floor(totalMinutes / 60);
  const remainingMinutes = totalMinutes % 60;
  if (totalHours < 24) {
    return remainingMinutes > 0
      ? `${totalHours} h ${remainingMinutes} min`
      : `${totalHours} h`;
  }

  const days = Math.floor(totalHours / 24);
  const remainingHours = totalHours % 24;
  return remainingHours > 0 ? `${days} j ${remainingHours} h` : `${days} j`;
}

@Component({
  imports: [CommonModule, FormsModule],
  selector: 'app-advisor-dashboard',
  styleUrl: './advisor-dashboard.css',
  templateUrl: './advisor-dashboard.html',
})
export class AdvisorDashboard implements OnInit {
  private readonly creditService = inject(CreditService);
  public readonly loadingService = inject(LoadingService);

  readonly requests = signal<CreditRequest[]>([]);
  readonly customersById = signal<Record<number, Customer>>({});

  readonly dateFrom = signal<string>('');
  readonly dateTo = signal<string>('');
  readonly activePreset = signal<PeriodPreset | 'CUSTOM'>('ALL');
  readonly statusFilter = signal<'ALL' | CreditStatus>('ALL');

  readonly errorMessage = signal<string | null>(null);
  readonly actionMessage = signal<string | null>(null);
  readonly processingId = signal<string | null>(null);
  readonly commentsById = signal<Record<string, string>>({});

  readonly periodFilteredRequests = computed(() => {
    const fromMs = parseLocalDateBoundary(this.dateFrom(), false);
    const toMs = parseLocalDateBoundary(this.dateTo(), true);

    return this.requests()
      .filter((request) => {
        const createdMs = new Date(request.createdAt).getTime();
        if (!Number.isFinite(createdMs)) {
          return false;
        }
        if (fromMs !== null && createdMs < fromMs) {
          return false;
        }
        if (toMs !== null && createdMs > toMs) {
          return false;
        }
        return true;
      })
      .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime());
  });

  readonly tableRequests = computed(() => {
    const status = this.statusFilter();
    const filtered = this.periodFilteredRequests();
    return status === 'ALL' ? filtered : filtered.filter((req) => req.status === status);
  });

  readonly totalCount = computed(() => this.periodFilteredRequests().length);

  readonly pendingCount = computed(
    () => this.periodFilteredRequests().filter((req) => req.status === 'PENDING').length
  );

  readonly acceptedCount = computed(
    () => this.periodFilteredRequests().filter((req) => req.status === 'ACCEPTED').length
  );

  readonly rejectedCount = computed(
    () => this.periodFilteredRequests().filter((req) => req.status === 'REJECTED').length
  );

  readonly processedCount = computed(() => this.acceptedCount() + this.rejectedCount());

  readonly averageDecisionDelayMs = computed<number | null>(() => {
    const delays = this.periodFilteredRequests()
      .map(computeDecisionDelayMs)
      .filter((delay): delay is number => delay !== null);

    if (delays.length === 0) {
      return null;
    }
    const sum = delays.reduce((acc, value) => acc + value, 0);
    return sum / delays.length;
  });

  readonly formattedAverageDelay = computed(() =>
    formatDurationMs(this.averageDecisionDelayMs())
  );

  ngOnInit(): void {
    this.loadDashboard();
  }

  loadDashboard(): void {
    this.errorMessage.set(null);
    this.creditService.getAllCreditRequests().subscribe({
      next: (items) => this.requests.set(items),
      error: (err) => {
        this.requests.set([]);
        this.errorMessage.set(
          this.extractErrorMessage(err, 'Impossible de charger les demandes de crédit.')
        );
      },
    });

    this.creditService.getCustomers().subscribe({
      next: (customers) => {
        const map: Record<number, Customer> = {};
        for (const customer of customers) {
          map[customer.id] = customer;
        }
        this.customersById.set(map);
      },
      error: () => {
        // Customer names are optional enrichment; fall back to Client #id
      },
    });
  }

  applyPreset(preset: PeriodPreset): void {
    this.activePreset.set(preset);
    if (preset === 'ALL') {
      this.dateFrom.set('');
      this.dateTo.set('');
      return;
    }

    const now = new Date();
    const today = toLocalDateInputValue(now);

    if (preset === 'TODAY') {
      this.dateFrom.set(today);
      this.dateTo.set(today);
      return;
    }

    if (preset === 'LAST_7_DAYS') {
      const start = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 6);
      this.dateFrom.set(toLocalDateInputValue(start));
      this.dateTo.set(today);
      return;
    }

    if (preset === 'LAST_30_DAYS') {
      const start = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 29);
      this.dateFrom.set(toLocalDateInputValue(start));
      this.dateTo.set(today);
      return;
    }

    const monthStart = new Date(now.getFullYear(), now.getMonth(), 1);
    this.dateFrom.set(toLocalDateInputValue(monthStart));
    this.dateTo.set(today);
  }

  onDateFromChange(value: string): void {
    this.dateFrom.set(value);
    this.activePreset.set(value || this.dateTo() ? 'CUSTOM' : 'ALL');
  }

  onDateToChange(value: string): void {
    this.dateTo.set(value);
    this.activePreset.set(this.dateFrom() || value ? 'CUSTOM' : 'ALL');
  }

  updateComment(requestId: string, comment: string): void {
    this.commentsById.update((current) => ({ ...current, [requestId]: comment }));
  }

  acceptRequest(request: CreditRequest): void {
    this.processDecision(request, 'ACCEPT');
  }

  rejectRequest(request: CreditRequest): void {
    this.processDecision(request, 'REJECT');
  }

  getCustomerLabel(customerId: number): string {
    const customer = this.customersById()[customerId];
    return customer ? `${customer.name} (#${customerId})` : `Client #${customerId}`;
  }

  getRequestDelayLabel(request: CreditRequest): string {
    return formatDurationMs(computeDecisionDelayMs(request));
  }

  getStatusLabel(status: CreditStatus): string {
    return CREDIT_STATUS_LABELS[status] ?? status;
  }

  getStatusBadgeClass(status: CreditStatus): string {
    return CREDIT_STATUS_BADGES[status] ?? 'text-bg-secondary';
  }

  getTypeLabel(type: string): string {
    return CREDIT_TYPE_LABELS[type] ?? type;
  }

  private processDecision(request: CreditRequest, decision: 'ACCEPT' | 'REJECT'): void {
    if (this.processingId() !== null || request.status !== 'PENDING') {
      return;
    }

    const comment = this.commentsById()[request.id] ?? '';
    this.processingId.set(request.id);
    this.errorMessage.set(null);
    this.actionMessage.set(null);

    const request$ =
      decision === 'ACCEPT'
        ? this.creditService.acceptCreditRequest(request.id, comment)
        : this.creditService.rejectCreditRequest(request.id, comment);

    request$.subscribe({
      next: (updated) => {
        this.processingId.set(null);
        this.requests.update((items) =>
          items.map((item) => (item.id === updated.id ? updated : item))
        );
        this.actionMessage.set(
          decision === 'ACCEPT'
            ? `Demande ${updated.id} acceptée.`
            : `Demande ${updated.id} refusée.`
        );
      },
      error: (err) => {
        this.processingId.set(null);
        this.errorMessage.set(
          this.extractErrorMessage(err, 'Erreur lors du traitement de la demande.')
        );
      },
    });
  }

  private extractErrorMessage(err: unknown, fallback: string): string {
    const httpErr = err as {
      error?: { detail?: string; message?: string } | string;
      message?: string;
    };
    if (httpErr?.error && typeof httpErr.error === 'object') {
      return httpErr.error.detail || httpErr.error.message || fallback;
    }
    if (typeof httpErr?.error === 'string' && httpErr.error.trim().length > 0) {
      return httpErr.error;
    }
    return httpErr?.message || fallback;
  }
}
