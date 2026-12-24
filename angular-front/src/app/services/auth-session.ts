import { Injectable, Injector, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import Keycloak, { KeycloakProfile } from 'keycloak-js';
import { Observable } from 'rxjs';
import { Customer } from '../model/credit.model';

export const KEYCLOAK_CONFIG = {
  url: 'http://localhost:8180',
  realm: 'ebank',
  clientId: 'ebank-front',
} as const;

export const GATEWAY_URL = 'http://localhost:9999';

interface EbankTokenClaims {
  [key: string]: unknown;
  customer_id?: number | string;
  realm_access?: { roles?: string[] };
  preferred_username?: string;
  email?: string;
  name?: string;
  given_name?: string;
  family_name?: string;
}

export interface AuthenticatedUser {
  username: string;
  name: string;
  email: string;
  roles: string[];
  customerId: number | null;
  isClient: boolean;
  isAdvisor: boolean;
}

@Injectable({
  providedIn: 'root',
})
export class AuthSessionService {
  private readonly injector = inject(Injector);
  private readonly keycloak = new Keycloak({ ...KEYCLOAK_CONFIG });
  private initPromise: Promise<void> | null = null;

  private readonly authenticatedSignal = signal(false);
  private readonly tokenParsedSignal = signal<EbankTokenClaims | null>(null);
  private readonly profileSignal = signal<KeycloakProfile | null>(null);

  readonly isAuthenticated = computed(() => this.authenticatedSignal());

  readonly roles = computed<string[]>(() => {
    const roles = this.tokenParsedSignal()?.realm_access?.roles;
    return Array.isArray(roles) ? [...roles] : [];
  });

  readonly isClient = computed(() => this.hasRole('CLIENT'));
  readonly isAdvisor = computed(() => this.hasRole('CONSEILLER'));

  readonly username = computed(() => this.tokenParsedSignal()?.preferred_username ?? '');
  readonly email = computed(
    () => this.profileSignal()?.email ?? this.tokenParsedSignal()?.email ?? ''
  );

  readonly fullName = computed(() => {
    const profile = this.profileSignal();
    const fromProfile = [profile?.firstName, profile?.lastName].filter(Boolean).join(' ').trim();
    if (fromProfile) {
      return fromProfile;
    }
    const token = this.tokenParsedSignal();
    const fromToken = [token?.given_name, token?.family_name].filter(Boolean).join(' ').trim();
    return token?.name || fromToken || this.username();
  });

  readonly customerId = computed<number | null>(() => {
    const raw = this.tokenParsedSignal()?.customer_id;
    if (typeof raw === 'number' && Number.isFinite(raw)) {
      return raw;
    }
    if (typeof raw === 'string' && raw.trim().length > 0) {
      const parsed = Number(raw);
      return Number.isFinite(parsed) ? parsed : null;
    }
    return null;
  });

  readonly currentCustomer = computed<Customer | null>(() => {
    const id = this.customerId();
    if (id === null) {
      return null;
    }
    return {
      id,
      name: this.fullName() || this.username() || `Client #${id}`,
      email: this.email(),
    };
  });

  readonly currentUser = computed<AuthenticatedUser | null>(() => {
    if (!this.isAuthenticated()) {
      return null;
    }
    return {
      username: this.username(),
      name: this.fullName() || this.username(),
      email: this.email(),
      roles: this.roles(),
      customerId: this.customerId(),
      isClient: this.isClient(),
      isAdvisor: this.isAdvisor(),
    };
  });

  initialize(): Promise<void> {
    if (this.initPromise) {
      return this.initPromise;
    }
    this.initPromise = this.keycloak
      .init({
        onLoad: 'login-required',
        pkceMethod: 'S256',
        checkLoginIframe: false,
      })
      .then(async (authenticated) => {
        this.authenticatedSignal.set(authenticated);
        this.applyToken();
        this.keycloak.onAuthSuccess = () => this.applyToken();
        this.keycloak.onAuthRefreshSuccess = () => this.applyToken();
        this.keycloak.onAuthRefreshError = () => this.clearSession();
        this.keycloak.onAuthLogout = () => this.clearSession();
        this.keycloak.onTokenExpired = () => {
          this.keycloak
            .updateToken(30)
            .then(() => this.applyToken())
            .catch(() => this.login());
        };
        if (authenticated) {
          await this.loadProfile();
        }
      })
      .catch((error) => {
        console.error('Initialisation Keycloak impossible', error);
      });
    return this.initPromise;
  }

  login(redirectUri: string = window.location.href): Promise<void> {
    return this.keycloak.login({ redirectUri });
  }

  logout(): Promise<void> {
    this.clearSession();
    return this.keycloak.logout({ redirectUri: window.location.origin });
  }

  hasRole(role: string): boolean {
    return this.roles().includes(role);
  }

  hasAnyRole(roles: string[]): boolean {
    return roles.some((role) => this.hasRole(role));
  }

  homeRoute(): string {
    if (this.isAdvisor()) {
      return '/advisor';
    }
    if (this.isClient()) {
      return '/credits';
    }
    return '/forbidden';
  }

  async getValidToken(minValiditySeconds = 30): Promise<string | null> {
    if (!this.isAuthenticated()) {
      return null;
    }
    try {
      await this.keycloak.updateToken(minValiditySeconds);
      this.applyToken();
      return this.keycloak.token ?? null;
    } catch {
      this.clearSession();
      await this.login();
      return null;
    }
  }

  getCustomers(): Observable<Customer[]> {
    return this.http().get<Customer[]>(`${GATEWAY_URL}/CUSTOMER-SERVICE/customers`);
  }

  createCustomer(payload: { name: string; email: string }): Observable<Customer> {
    return this.http().post<Customer>(`${GATEWAY_URL}/CUSTOMER-SERVICE/customer`, payload);
  }

  private http(): HttpClient {
    // Resolution paresseuse pour eviter un cycle DI avec l'intercepteur HTTP.
    return this.injector.get(HttpClient);
  }

  private applyToken(): void {
    const parsed = this.keycloak.tokenParsed as unknown as EbankTokenClaims | undefined;
    this.authenticatedSignal.set(Boolean(this.keycloak.authenticated));
    this.tokenParsedSignal.set(parsed ?? null);
  }

  private async loadProfile(): Promise<void> {
    try {
      const profile = await this.keycloak.loadUserProfile();
      this.profileSignal.set(profile);
    } catch {
      // Le profil est optionnel : les claims du jeton suffisent.
    }
  }

  private clearSession(): void {
    this.authenticatedSignal.set(false);
    this.tokenParsedSignal.set(null);
    this.profileSignal.set(null);
  }
}
