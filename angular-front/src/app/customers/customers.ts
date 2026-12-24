import { CommonModule } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { Customer } from '../model/credit.model';
import { AuthSessionService } from '../services/auth-session';
import { LoadingService } from '../services/loading';

@Component({
  imports: [CommonModule, FormsModule, ReactiveFormsModule],
  selector: 'app-customers',
  styleUrl: './customers.css',
  templateUrl: './customers.html',
})
export class Customers implements OnInit {
  private readonly authSession = inject(AuthSessionService);
  public readonly loadingService = inject(LoadingService);

  readonly customers = signal<Customer[]>([]);
  readonly searchTerm = signal<string>('');
  readonly errorMessage = signal<string | null>(null);

  readonly creating = signal<boolean>(false);
  readonly createError = signal<string | null>(null);
  readonly createdCustomer = signal<Customer | null>(null);

  readonly customerForm = new FormGroup({
    name: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required, Validators.minLength(2)],
    }),
    email: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
  });

  readonly filteredCustomers = computed(() => {
    const query = this.searchTerm().trim().toLowerCase();
    if (!query) {
      return this.customers();
    }
    return this.customers().filter(
      (customer) =>
        customer.name.toLowerCase().includes(query) ||
        customer.email.toLowerCase().includes(query) ||
        String(customer.id).includes(query)
    );
  });

  readonly activeCustomerId = computed(() => this.authSession.currentCustomer()?.id ?? null);

  ngOnInit(): void {
    this.loadCustomers();
  }

  loadCustomers(): void {
    this.errorMessage.set(null);
    this.authSession.getCustomers().subscribe({
      next: (list) => this.customers.set(list),
      error: (err) => {
        this.customers.set([]);
        this.errorMessage.set(
          err?.statusText || err?.message || 'Erreur lors du chargement de la liste des clients.'
        );
      },
    });
  }

  addCustomer(): void {
    this.createError.set(null);
    this.createdCustomer.set(null);

    if (this.customerForm.invalid || this.creating()) {
      this.customerForm.markAllAsTouched();
      return;
    }

    const name = this.customerForm.controls.name.value.trim();
    const email = this.customerForm.controls.email.value.trim();
    if (name.length < 2) {
      this.customerForm.controls.name.setErrors({ minlength: true });
      this.customerForm.markAllAsTouched();
      return;
    }

    this.creating.set(true);
    this.authSession.createCustomer({ name, email }).subscribe({
      next: (created) => {
        this.creating.set(false);
        this.createdCustomer.set(created);
        this.customers.update((list) => [...list, created]);
        this.customerForm.reset({ name: '', email: '' });
      },
      error: (err) => {
        this.creating.set(false);
        this.createError.set(
          err?.error?.message || err?.statusText || err?.message || "Impossible d'ajouter le client."
        );
      },
    });
  }

  selectAsConnected(customer: Customer): void {
    this.authSession.login(customer);
  }
}
