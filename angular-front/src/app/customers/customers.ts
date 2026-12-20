import { CommonModule } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Customer } from '../model/credit.model';
import { AuthSessionService } from '../services/auth-session';
import { LoadingService } from '../services/loading';

@Component({
  imports: [CommonModule, FormsModule],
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

  selectAsConnected(customer: Customer): void {
    this.authSession.login(customer);
  }
}
