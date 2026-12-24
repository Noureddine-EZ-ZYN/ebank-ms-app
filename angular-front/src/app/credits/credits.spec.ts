import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { Credits } from './credits';
import { CreditService } from '../services/credit';
import { AuthSessionService } from '../services/auth-session';
import { CreditRequest, Customer } from '../model/credit.model';

describe('Credits', () => {
  let component: Credits;
  let fixture: ComponentFixture<Credits>;
  let creditServiceMock: {
    getCustomers: ReturnType<typeof vi.fn>;
    getCustomerCreditRequests: ReturnType<typeof vi.fn>;
    createCreditRequest: ReturnType<typeof vi.fn>;
  };

  const mockCustomers: Customer[] = [
    { id: 1, name: 'Mohammed', email: 'Mohammed@gmail.com' },
    { id: 2, name: 'Imane', email: 'Imane@gmail.com' },
  ];

  const mockCreatedRequest: CreditRequest = {
    id: 'ref-1234-abcd',
    customerId: 1,
    amount: 15000,
    durationMonths: 24,
    type: 'PERSONAL',
    status: 'PENDING',
    createdAt: '2026-12-20T19:50:00',
  };

  beforeEach(async () => {
    creditServiceMock = {
      getCustomers: vi.fn().mockReturnValue(of(mockCustomers)),
      getCustomerCreditRequests: vi.fn().mockReturnValue(of([])),
      createCreditRequest: vi.fn().mockReturnValue(of(mockCreatedRequest)),
    };

    await TestBed.configureTestingModule({
      imports: [Credits],
      providers: [
        { provide: CreditService, useValue: creditServiceMock },
        {
          provide: AuthSessionService,
          useValue: {
            currentCustomer: signal<Customer | null>(mockCustomers[0]),
          },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(Credits);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should load credit requests for the customer from the Keycloak session', () => {
    expect(creditServiceMock.getCustomers).not.toHaveBeenCalled();
    expect(component.selectedCustomerId()).toBe(1);
    expect(creditServiceMock.getCustomerCreditRequests).toHaveBeenCalledWith(1);
  });

  it('should require valid amount and duration before showing confirmation', () => {
    component.prepareSubmission();
    expect(component.awaitingConfirmation()).toBe(false);

    component.creditForm.setValue({
      amount: 15000,
      durationMonths: 24,
      type: 'PERSONAL',
    });
    component.prepareSubmission();
    expect(component.awaitingConfirmation()).toBe(true);
  });

  it('should submit credit request on confirmation and display the reference', () => {
    component.creditForm.setValue({
      amount: 15000,
      durationMonths: 24,
      type: 'PERSONAL',
    });
    component.prepareSubmission();
    component.confirmDeposit();
    fixture.detectChanges();

    expect(creditServiceMock.createCreditRequest).toHaveBeenCalledWith({
      customerId: 1,
      amount: 15000,
      durationMonths: 24,
      type: 'PERSONAL',
    });
    expect(component.submittedRequest()?.id).toBe('ref-1234-abcd');
    expect(component.awaitingConfirmation()).toBe(false);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('ref-1234-abcd');
  });

  it('should expose backend validation errors when deposit fails', () => {
    creditServiceMock.createCreditRequest.mockReturnValue(
      throwError(() => ({
        error: { errors: { amount: 'amount must be greater than 0' } },
      }))
    );

    component.creditForm.setValue({
      amount: 15000,
      durationMonths: 24,
      type: 'PERSONAL',
    });
    component.prepareSubmission();
    component.confirmDeposit();
    fixture.detectChanges();

    expect(component.errorMessage()).toBe('amount must be greater than 0');
    expect(component.submittedRequest()).toBeNull();
  });
});
