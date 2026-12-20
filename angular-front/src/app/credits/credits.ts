import { CommonModule } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import {
  CreateCreditRequestPayload,
  CreditRequest,
  CreditStatus,
  CreditType,
  Customer,
} from '../model/credit.model';
import { CreditService } from '../services/credit';
import { AuthSessionService } from '../services/auth-session';
import { LoadingService } from '../services/loading';

const CREDIT_TYPE_LABELS: Record<string, string> = {
  PERSONAL: 'Personnel',
  MORTGAGE: 'Immobilier',
  AUTO: 'Automobile',
};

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

@Component({
  imports: [CommonModule, FormsModule, ReactiveFormsModule],
  selector: 'app-credits',
  styleUrl: './credits.css',
  templateUrl: './credits.html',
})
export class Credits implements OnInit {
  private readonly creditService = inject(CreditService);
  private readonly authSession = inject(AuthSessionService);
  public readonly loadingService = inject(LoadingService);

  readonly creditTypes: { value: CreditType; label: string }[] = [
    { value: 'PERSONAL', label: 'Crédit personnel (PERSONAL)' },
    { value: 'AUTO', label: 'Crédit automobile (AUTO)' },
    { value: 'MORTGAGE', label: 'Crédit immobilier (MORTGAGE)' },
  ];

  readonly customers = signal<Customer[]>([]);
  readonly selectedCustomerId = signal<number>(1);
  readonly customersError = signal<string | null>(null);

  readonly awaitingConfirmation = signal<boolean>(false);
  readonly submitting = signal<boolean>(false);
  readonly submittedRequest = signal<CreditRequest | null>(null);
  readonly errorMessage = signal<string | null>(null);
  readonly copiedReference = signal<boolean>(false);

  readonly customerRequests = signal<CreditRequest[]>([]);
  readonly historyError = signal<string | null>(null);

  readonly selectedCustomer = computed(
    () => this.customers().find((c) => c.id === this.selectedCustomerId()) ?? null
  );

  readonly creditForm = new FormGroup({
    amount: new FormControl<number | null>(null, [Validators.required, Validators.min(0.01)]),
    durationMonths: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(1),
      Validators.max(480),
      Validators.pattern(/^\d+$/),
    ]),
    type: new FormControl<CreditType>('PERSONAL', {
      nonNullable: true,
      validators: [Validators.required],
    }),
  });

  ngOnInit(): void {
    this.loadCustomers();
  }

  onCustomerChange(customerId: number | string): void {
    const parsedId = Number(customerId);
    if (!Number.isFinite(parsedId) || parsedId <= 0) return;

    this.selectedCustomerId.set(parsedId);
    const matched = this.customers().find((c) => c.id === parsedId);
    if (matched) {
      this.authSession.login(matched);
    }
    this.awaitingConfirmation.set(false);
    this.submittedRequest.set(null);
    this.errorMessage.set(null);
    this.loadCustomerRequests(parsedId);
  }

  prepareSubmission(): void {
    this.errorMessage.set(null);
    this.submittedRequest.set(null);
    this.copiedReference.set(false);

    if (this.creditForm.invalid) {
      this.creditForm.markAllAsTouched();
      return;
    }

    this.awaitingConfirmation.set(true);
  }

  cancelConfirmation(): void {
    this.awaitingConfirmation.set(false);
  }

  confirmDeposit(): void {
    if (this.creditForm.invalid || this.submitting()) {
      return;
    }

    const { amount, durationMonths, type } = this.creditForm.getRawValue();
    if (amount === null || durationMonths === null) {
      return;
    }

    const payload: CreateCreditRequestPayload = {
      customerId: this.selectedCustomerId(),
      amount: Number(amount),
      durationMonths: Number(durationMonths),
      type,
    };

    this.submitting.set(true);
    this.errorMessage.set(null);

    this.creditService.createCreditRequest(payload).subscribe({
      next: (created) => {
        this.submitting.set(false);
        this.awaitingConfirmation.set(false);
        this.submittedRequest.set(created);
        this.creditForm.reset({ amount: null, durationMonths: null, type: 'PERSONAL' });
        this.customerRequests.update((requests) => [
          created,
          ...requests.filter((item) => item.id !== created.id),
        ]);
      },
      error: (err) => {
        this.submitting.set(false);
        this.awaitingConfirmation.set(false);
        this.errorMessage.set(this.extractErrorMessage(err));
      },
    });
  }

  copyReference(reference: string): void {
    if (!navigator?.clipboard) return;
    navigator.clipboard.writeText(reference).then(() => {
      this.copiedReference.set(true);
      setTimeout(() => this.copiedReference.set(false), 2000);
    });
  }

  getTypeLabel(type: string): string {
    return CREDIT_TYPE_LABELS[type] ?? type;
  }

  getStatusLabel(status: CreditStatus): string {
    return CREDIT_STATUS_LABELS[status] ?? status;
  }

  getStatusBadgeClass(status: CreditStatus): string {
    return CREDIT_STATUS_BADGES[status] ?? 'text-bg-secondary';
  }

  private loadCustomers(): void {
    this.customersError.set(null);
    const authenticated = this.authSession.currentCustomer();
    if (authenticated) {
      this.selectedCustomerId.set(authenticated.id);
    }

    this.creditService.getCustomers().subscribe({
      next: (list) => {
        this.customers.set(list);
        if (list.length > 0) {
          const preferred = authenticated && list.some((c) => c.id === authenticated.id)
            ? authenticated.id
            : list[0].id;
          this.selectedCustomerId.set(preferred);
          this.loadCustomerRequests(preferred);
        }
      },
      error: () => {
        this.customersError.set(
          'Impossible de charger la liste des clients. Vous pouvez saisir un identifiant client manuellement.'
        );
        this.loadCustomerRequests(this.selectedCustomerId());
      },
    });
  }

  private loadCustomerRequests(customerId: number): void {
    this.historyError.set(null);
    this.creditService.getCustomerCreditRequests(customerId).subscribe({
      next: (requests) => this.customerRequests.set(requests),
      error: () => {
        this.customerRequests.set([]);
        this.historyError.set('Impossible de charger les demandes de crédit existantes.');
      },
    });
  }

  private extractErrorMessage(err: unknown): string {
    const httpErr = err as {
      error?: { detail?: string; errors?: Record<string, string>; message?: string } | string;
      message?: string;
    };

    if (httpErr?.error && typeof httpErr.error === 'object') {
      const fieldErrors = httpErr.error.errors;
      if (fieldErrors && Object.keys(fieldErrors).length > 0) {
        return Object.values(fieldErrors).join(' · ');
      }
      if (httpErr.error.detail) {
        return httpErr.error.detail;
      }
      if (httpErr.error.message) {
        return httpErr.error.message;
      }
    }

    if (typeof httpErr?.error === 'string' && httpErr.error.trim().length > 0) {
      return httpErr.error;
    }

    return httpErr?.message || 'Erreur lors du dépôt de la demande de crédit.';
  }
}
