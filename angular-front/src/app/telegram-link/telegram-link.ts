import { CommonModule } from '@angular/common';
import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Customer } from '../model/credit.model';
import { TelegramBotInfo, TelegramLinkStatus } from '../model/telegram.model';
import { AuthSessionService } from '../services/auth-session';
import { TelegramLinkService } from '../services/telegram-link';

@Component({
  imports: [CommonModule, ReactiveFormsModule],
  selector: 'app-telegram-link',
  styleUrl: './telegram-link.css',
  templateUrl: './telegram-link.html',
})
export class TelegramLink implements OnInit {
  private readonly destroyRef = inject(DestroyRef);
  private readonly telegramLinkService = inject(TelegramLinkService);
  public readonly authSession = inject(AuthSessionService);

  readonly customers = signal<Customer[]>([]);
  readonly linkStatus = signal<TelegramLinkStatus | null>(null);
  readonly botInfo = signal<TelegramBotInfo | null>(null);
  readonly errorMessage = signal<string | null>(null);
  readonly loginError = signal<string | null>(null);
  readonly busy = signal<boolean>(false);
  readonly copiedCode = signal<boolean>(false);

  private pollTimer: ReturnType<typeof setInterval> | null = null;

  readonly deepLinkUrl = computed(() => {
    const status = this.linkStatus();
    const info = this.botInfo();
    if (!status?.linkCode || !info?.botUsername) {
      return null;
    }
    return `https://t.me/${info.botUsername}?start=${encodeURIComponent(status.linkCode)}`;
  });

  readonly loginForm = new FormGroup({
    email: new FormControl<string>('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
  });

  readonly directLinkForm = new FormGroup({
    telegramChatId: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(1),
      Validators.pattern(/^\d+$/),
    ]),
    telegramUsername: new FormControl<string>('', { nonNullable: true }),
  });

  constructor() {
    this.destroyRef.onDestroy(() => this.stopPolling());
  }

  ngOnInit(): void {
    this.loadCustomers();
    const customer = this.authSession.currentCustomer();
    if (customer) {
      this.refreshStatusAndBotInfo(customer.id);
    }
  }

  loginWithEmail(): void {
    this.loginError.set(null);
    if (this.loginForm.invalid) {
      this.loginForm.markAllAsTouched();
      return;
    }

    const email = this.loginForm.controls.email.value.trim().toLowerCase();
    const match = this.customers().find((c) => c.email.toLowerCase() === email);
    if (!match) {
      this.loginError.set('Aucun client E-Bank trouvé avec cet email.');
      return;
    }

    this.selectAuthenticatedCustomer(match);
  }

  selectAuthenticatedCustomer(customer: Customer): void {
    this.loginError.set(null);
    this.errorMessage.set(null);
    this.authSession.login(customer);
    this.refreshStatusAndBotInfo(customer.id);
  }

  logout(): void {
    this.stopPolling();
    this.authSession.logout();
    this.linkStatus.set(null);
    this.errorMessage.set(null);
    this.directLinkForm.reset({ telegramChatId: null, telegramUsername: '' });
  }

  generateCode(): void {
    const customer = this.authSession.currentCustomer();
    if (!customer || this.busy()) return;

    this.busy.set(true);
    this.errorMessage.set(null);
    this.copiedCode.set(false);

    this.telegramLinkService.generateCode(customer.id).subscribe({
      next: (status) => {
        this.busy.set(false);
        this.linkStatus.set(status);
        this.startPolling(customer.id);
      },
      error: (err) => {
        this.busy.set(false);
        this.errorMessage.set(this.extractError(err, 'Impossible de générer le code Telegram.'));
      },
    });
  }

  submitDirectLink(): void {
    const customer = this.authSession.currentCustomer();
    if (!customer || this.busy()) return;

    if (this.directLinkForm.invalid) {
      this.directLinkForm.markAllAsTouched();
      return;
    }

    const chatId = Number(this.directLinkForm.controls.telegramChatId.value);
    const username = this.directLinkForm.controls.telegramUsername.value.trim();

    this.busy.set(true);
    this.errorMessage.set(null);

    this.telegramLinkService.linkDirectly(customer.id, chatId, username || undefined).subscribe({
      next: (status) => {
        this.busy.set(false);
        this.stopPolling();
        this.linkStatus.set(status);
        this.directLinkForm.reset({ telegramChatId: null, telegramUsername: '' });
      },
      error: (err) => {
        this.busy.set(false);
        this.errorMessage.set(this.extractError(err, "Échec de l'association Telegram."));
      },
    });
  }

  refreshStatus(): void {
    const customer = this.authSession.currentCustomer();
    if (!customer) return;

    this.telegramLinkService.getLinkStatus(customer.id).subscribe({
      next: (status) => {
        this.linkStatus.set(status);
        if (status.linked) {
          this.stopPolling();
        }
      },
      error: (err) => {
        this.errorMessage.set(this.extractError(err, 'Impossible de récupérer le statut Telegram.'));
      },
    });
  }

  unlinkAccount(): void {
    const customer = this.authSession.currentCustomer();
    if (!customer || this.busy()) return;

    this.busy.set(true);
    this.errorMessage.set(null);

    this.telegramLinkService.unlink(customer.id).subscribe({
      next: () => {
        this.busy.set(false);
        this.stopPolling();
        this.refreshStatus();
      },
      error: (err) => {
        this.busy.set(false);
        this.errorMessage.set(this.extractError(err, 'Impossible de dissocier le compte Telegram.'));
      },
    });
  }

  copyLinkCommand(code: string): void {
    if (!navigator?.clipboard) return;
    navigator.clipboard.writeText(`/link ${code}`).then(() => {
      this.copiedCode.set(true);
      setTimeout(() => this.copiedCode.set(false), 2000);
    });
  }

  private loadCustomers(): void {
    this.authSession.getCustomers().subscribe({
      next: (list) => this.customers.set(list),
      error: () => {
        this.loginError.set('Impossible de charger la liste des clients E-Bank.');
      },
    });
  }

  private refreshStatusAndBotInfo(customerId: number): void {
    this.telegramLinkService.getLinkStatus(customerId).subscribe({
      next: (status) => {
        this.linkStatus.set(status);
        if (!status.linked && status.linkCode) {
          this.startPolling(customerId);
        } else {
          this.stopPolling();
        }
      },
      error: (err) => {
        this.errorMessage.set(this.extractError(err, 'Impossible de charger le statut Telegram.'));
      },
    });

    this.telegramLinkService.getBotInfo().subscribe({
      next: (info) => this.botInfo.set(info),
      error: () => {
        // Optional metadata; deep link button is simply omitted if bot info is unavailable
      },
    });
  }

  private startPolling(customerId: number): void {
    this.stopPolling();
    this.pollTimer = setInterval(() => {
      this.telegramLinkService.getLinkStatus(customerId).subscribe({
        next: (status) => {
          this.linkStatus.set(status);
          if (status.linked) {
            this.stopPolling();
          }
        },
      });
    }, 4000);
  }

  private stopPolling(): void {
    if (this.pollTimer !== null) {
      clearInterval(this.pollTimer);
      this.pollTimer = null;
    }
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
