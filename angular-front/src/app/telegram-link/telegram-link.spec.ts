import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { TelegramLink } from './telegram-link';
import { AuthSessionService } from '../services/auth-session';
import { TelegramLinkService } from '../services/telegram-link';
import { Customer } from '../model/credit.model';
import { TelegramLinkStatus } from '../model/telegram.model';

describe('TelegramLink', () => {
  let component: TelegramLink;
  let fixture: ComponentFixture<TelegramLink>;
  const currentCustomerSignal = signal<Customer | null>(null);

  let authSessionMock: {
    currentCustomer: ReturnType<typeof signal<Customer | null>>;
    isAuthenticated: () => boolean;
    getCustomers: ReturnType<typeof vi.fn>;
    login: ReturnType<typeof vi.fn>;
    logout: ReturnType<typeof vi.fn>;
  };

  let telegramLinkServiceMock: {
    getLinkStatus: ReturnType<typeof vi.fn>;
    generateCode: ReturnType<typeof vi.fn>;
    linkDirectly: ReturnType<typeof vi.fn>;
    unlink: ReturnType<typeof vi.fn>;
    getBotInfo: ReturnType<typeof vi.fn>;
  };

  const mockCustomers: Customer[] = [
    { id: 1, name: 'Mohammed', email: 'Mohammed@gmail.com' },
  ];

  const unlinkedStatus: TelegramLinkStatus = {
    customerId: 1,
    customerName: 'Mohammed',
    customerEmail: 'Mohammed@gmail.com',
    linked: false,
    telegramChatId: null,
    telegramUsername: null,
    telegramDisplayName: null,
    linkCode: null,
    codeExpiresAt: null,
    linkedAt: null,
  };

  beforeEach(async () => {
    currentCustomerSignal.set(null);
    authSessionMock = {
      currentCustomer: currentCustomerSignal,
      isAuthenticated: () => currentCustomerSignal() !== null,
      getCustomers: vi.fn().mockReturnValue(of(mockCustomers)),
      login: vi.fn((c: Customer) => currentCustomerSignal.set(c)),
      logout: vi.fn(() => currentCustomerSignal.set(null)),
    };

    telegramLinkServiceMock = {
      getLinkStatus: vi.fn().mockReturnValue(of(unlinkedStatus)),
      generateCode: vi.fn().mockReturnValue(
        of({ ...unlinkedStatus, linkCode: 'EBK-XYZ123' })
      ),
      linkDirectly: vi.fn().mockReturnValue(
        of({ ...unlinkedStatus, linked: true, telegramChatId: 555444, telegramUsername: 'mohammed' })
      ),
      unlink: vi.fn().mockReturnValue(of(void 0)),
      getBotInfo: vi.fn().mockReturnValue(of({ configured: true, botUsername: 'ebank_test_bot' })),
    };

    await TestBed.configureTestingModule({
      imports: [TelegramLink],
      providers: [
        { provide: AuthSessionService, useValue: authSessionMock },
        { provide: TelegramLinkService, useValue: telegramLinkServiceMock },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(TelegramLink);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should authenticate customer by email and load link status', () => {
    component.loginForm.setValue({ email: 'mohammed@gmail.com' });
    component.loginWithEmail();
    fixture.detectChanges();

    expect(authSessionMock.login).toHaveBeenCalledWith(mockCustomers[0]);
    expect(telegramLinkServiceMock.getLinkStatus).toHaveBeenCalledWith(1);
  });

  it('should generate Telegram link code for authenticated session', () => {
    component.selectAuthenticatedCustomer(mockCustomers[0]);
    component.generateCode();
    fixture.detectChanges();

    expect(telegramLinkServiceMock.generateCode).toHaveBeenCalledWith(1);
    expect(component.linkStatus()?.linkCode).toBe('EBK-XYZ123');
    expect(component.deepLinkUrl()).toBe('https://t.me/ebank_test_bot?start=EBK-XYZ123');
  });

  it('should link directly using Telegram chat ID', () => {
    component.selectAuthenticatedCustomer(mockCustomers[0]);
    component.directLinkForm.setValue({ telegramChatId: 555444, telegramUsername: 'mohammed' });
    component.submitDirectLink();
    fixture.detectChanges();

    expect(telegramLinkServiceMock.linkDirectly).toHaveBeenCalledWith(1, 555444, 'mohammed');
    expect(component.linkStatus()?.linked).toBe(true);
  });
});
