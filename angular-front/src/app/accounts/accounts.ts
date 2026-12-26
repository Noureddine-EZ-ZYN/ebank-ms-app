import { CommonModule } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { Account, AccountType, CreateAccountPayload } from '../model/account.model';
import { Customer } from '../model/credit.model';
import { AccountService } from '../services/account';
import { AuthSessionService } from '../services/auth-session';
import { LoadingService } from '../services/loading';

@Component({
  imports: [CommonModule, FormsModule, ReactiveFormsModule],
  selector: 'app-accounts',
  styleUrl: './accounts.css',
  templateUrl: './accounts.html',
})
export class Accounts implements OnInit {
  private readonly accountService = inject(AccountService);
  private readonly authSession = inject(AuthSessionService);
  public readonly loadingService = inject(LoadingService);

  readonly accountTypes: { value: AccountType; label: string }[] = [
    { value: 'CURRENT-ACCOUNT', label: 'Compte courant (CURRENT-ACCOUNT)' },
    { value: 'SAVING-ACCOUNT', label: 'Compte épargne (SAVING-ACCOUNT)' },
  ];

  readonly accounts = signal<Account[]>([]);
  readonly customers = signal<Customer[]>([]);
  readonly searchTerm = signal<string>('');
  readonly errorMessage = signal<string | null>(null);

  readonly creating = signal<boolean>(false);
  readonly createError = signal<string | null>(null);
  readonly createdAccount = signal<Account | null>(null);

  readonly accountForm = new FormGroup({
    customerId: new FormControl<number | null>(null, [Validators.required, Validators.min(1)]),
    type: new FormControl<AccountType>('CURRENT-ACCOUNT', {
      nonNullable: true,
      validators: [Validators.required],
    }),
    balance: new FormControl<number | null>(null, [Validators.required, Validators.min(0)]),
  });

  readonly customersById = computed(() => {
    const map: Record<number, Customer> = {};
    for (const customer of this.customers()) {
      map[customer.id] = customer;
    }
    return map;
  });

  readonly filteredAccounts = computed(() => {
    const query = this.searchTerm().trim().toLowerCase();
    if (!query) {
      return this.accounts();
    }
    return this.accounts().filter((acc) => {
      const customerName = acc.customerId !== undefined
        ? (this.customersById()[acc.customerId]?.name ?? '').toLowerCase()
        : '';
      return (
        (acc.id ?? '').toLowerCase().includes(query) ||
        (acc.type ?? '').toLowerCase().includes(query) ||
        String(acc.customerId ?? '').includes(query) ||
        customerName.includes(query)
      );
    });
  });

  ngOnInit(): void {
    if (!this.authSession.isAdvisor()) {
      return;
    }
    this.loadAccounts();
    this.loadCustomers();
  }

  loadAccounts(): void {
    this.errorMessage.set(null);
    this.accountService.getAccounts().subscribe({
      next: (list) => this.accounts.set(list),
      error: (err) => {
        this.accounts.set([]);
        this.errorMessage.set(
          err?.statusText || err?.message || 'Erreur lors du chargement des comptes.'
        );
      },
    });
  }

  addAccount(): void {
    this.createError.set(null);
    this.createdAccount.set(null);

    if (this.accountForm.invalid || this.creating()) {
      this.accountForm.markAllAsTouched();
      return;
    }

    const { customerId, type, balance } = this.accountForm.getRawValue();
    if (customerId === null || balance === null) {
      return;
    }

    const payload: CreateAccountPayload = {
      customerId: Number(customerId),
      type,
      balance: Number(balance),
    };

    this.creating.set(true);
    this.accountService.createAccount(payload).subscribe({
      next: (created) => {
        this.creating.set(false);
        this.createdAccount.set(created);
        this.accounts.update((list) => [created, ...list]);
        this.accountForm.patchValue({ balance: null, type: 'CURRENT-ACCOUNT' });
      },
      error: (err) => {
        this.creating.set(false);
        this.createError.set(
          err?.error?.message || err?.statusText || err?.message || 'Impossible de créer le compte.'
        );
      },
    });
  }

  getCustomerLabel(customerId?: number): string {
    if (customerId === undefined || customerId === null) {
      return '—';
    }
    const customer = this.customersById()[customerId];
    return customer ? `${customer.name} (#${customerId})` : `#${customerId}`;
  }

  private loadCustomers(): void {
    const authenticated = this.authSession.currentCustomer();
    if (authenticated) {
      this.accountForm.patchValue({ customerId: authenticated.id });
    }

    if (!this.authSession.isAdvisor()) {
      return;
    }

    this.authSession.getCustomers().subscribe({
      next: (list) => {
        this.customers.set(list);
        if (this.accountForm.controls.customerId.value === null && list.length > 0) {
          const preferred = authenticated && list.some((c) => c.id === authenticated.id)
            ? authenticated.id
            : list[0].id;
          this.accountForm.patchValue({ customerId: preferred });
        }
      },
      error: () => {
        // Fallback: manual numeric customerId input still works
      },
    });
  }
}
