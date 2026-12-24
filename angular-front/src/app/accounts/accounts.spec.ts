import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { Accounts } from './accounts';
import { Account } from '../model/account.model';
import { Customer } from '../model/credit.model';
import { AccountService } from '../services/account';
import { AuthSessionService } from '../services/auth-session';

describe('Accounts', () => {
  let component: Accounts;
  let fixture: ComponentFixture<Accounts>;
  const currentCustomerSignal = signal<Customer | null>(null);

  let accountServiceMock: {
    getAccounts: ReturnType<typeof vi.fn>;
    createAccount: ReturnType<typeof vi.fn>;
  };

  let authSessionMock: {
    currentCustomer: ReturnType<typeof signal<Customer | null>>;
    getCustomers: ReturnType<typeof vi.fn>;
    isAdvisor: () => boolean;
  };

  const mockCustomers: Customer[] = [
    { id: 1, name: 'Mohammed', email: 'Mohammed@gmail.com' },
    { id: 2, name: 'Imane', email: 'Imane@gmail.com' },
  ];

  const mockAccounts: Account[] = [
    {
      id: 'acc-1',
      balance: 2500.5,
      createdAt: '2026-12-20T20:00:00',
      type: 'CURRENT-ACCOUNT',
      customerId: 1,
    },
  ];

  beforeEach(async () => {
    currentCustomerSignal.set(null);
    accountServiceMock = {
      getAccounts: vi.fn().mockReturnValue(of(mockAccounts)),
      createAccount: vi.fn().mockReturnValue(
        of({
          id: 'acc-2',
          balance: 8000,
          createdAt: '2026-12-20T23:30:00',
          type: 'SAVING-ACCOUNT',
          customerId: 2,
        })
      ),
    };

    authSessionMock = {
      currentCustomer: currentCustomerSignal,
      getCustomers: vi.fn().mockReturnValue(of(mockCustomers)),
      isAdvisor: () => true,
    };

    await TestBed.configureTestingModule({
      imports: [Accounts],
      providers: [
        { provide: AccountService, useValue: accountServiceMock },
        { provide: AuthSessionService, useValue: authSessionMock },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(Accounts);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should load accounts and customers', () => {
    expect(accountServiceMock.getAccounts).toHaveBeenCalled();
    expect(authSessionMock.getCustomers).toHaveBeenCalled();
    expect(component.accounts().length).toBe(1);
    expect(component.accountForm.controls.customerId.value).toBe(1);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('acc-1');
  });

  it('should validate form and create a new bank account', () => {
    component.addAccount();
    expect(accountServiceMock.createAccount).not.toHaveBeenCalled();

    component.accountForm.setValue({
      customerId: 2,
      type: 'SAVING-ACCOUNT',
      balance: 8000,
    });
    component.addAccount();
    fixture.detectChanges();

    expect(accountServiceMock.createAccount).toHaveBeenCalledWith({
      customerId: 2,
      type: 'SAVING-ACCOUNT',
      balance: 8000,
    });
    expect(component.accounts().length).toBe(2);
    expect(component.createdAccount()?.id).toBe('acc-2');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('acc-2');
  });

  it('should display an error when account creation fails', () => {
    accountServiceMock.createAccount.mockReturnValue(
      throwError(() => ({ error: { message: 'Customer not found' } }))
    );

    component.accountForm.setValue({
      customerId: 99,
      type: 'CURRENT-ACCOUNT',
      balance: 1000,
    });
    component.addAccount();
    fixture.detectChanges();

    expect(component.createError()).toBe('Customer not found');
    expect(component.createdAccount()).toBeNull();
  });
});
