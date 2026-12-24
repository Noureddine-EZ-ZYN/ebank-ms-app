import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { Customers } from './customers';
import { AuthSessionService } from '../services/auth-session';
import { Customer } from '../model/credit.model';

describe('Customers', () => {
  let component: Customers;
  let fixture: ComponentFixture<Customers>;
  const currentCustomerSignal = signal<Customer | null>(null);

  let authSessionMock: {
    currentCustomer: ReturnType<typeof signal<Customer | null>>;
    getCustomers: ReturnType<typeof vi.fn>;
    createCustomer: ReturnType<typeof vi.fn>;
    login: ReturnType<typeof vi.fn>;
  };

  const mockCustomers: Customer[] = [
    { id: 1, name: 'Mohammed', email: 'Mohammed@gmail.com' },
    { id: 2, name: 'Imane', email: 'Imane@gmail.com' },
  ];

  beforeEach(async () => {
    currentCustomerSignal.set(null);
    authSessionMock = {
      currentCustomer: currentCustomerSignal,
      getCustomers: vi.fn().mockReturnValue(of(mockCustomers)),
      createCustomer: vi.fn().mockReturnValue(
        of({ id: 3, name: 'Salma', email: 'Salma@gmail.com' })
      ),
      login: vi.fn((customer: Customer) => currentCustomerSignal.set(customer)),
    };

    await TestBed.configureTestingModule({
      imports: [Customers],
      providers: [{ provide: AuthSessionService, useValue: authSessionMock }],
    }).compileComponents();

    fixture = TestBed.createComponent(Customers);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should load and display the list of customers', () => {
    expect(authSessionMock.getCustomers).toHaveBeenCalled();
    expect(component.customers()).toEqual(mockCustomers);
    const content = (fixture.nativeElement as HTMLElement).textContent;
    expect(content).toContain('Mohammed');
    expect(content).toContain('Imane@gmail.com');
  });

  it('should filter customers by search term', () => {
    component.searchTerm.set('imane');
    expect(component.filteredCustomers()).toEqual([mockCustomers[1]]);
  });

  it('should validate form and create a new customer', () => {
    component.addCustomer();
    expect(authSessionMock.createCustomer).not.toHaveBeenCalled();

    component.customerForm.setValue({ name: 'Salma', email: 'Salma@gmail.com' });
    component.addCustomer();
    fixture.detectChanges();

    expect(authSessionMock.createCustomer).toHaveBeenCalledWith({
      name: 'Salma',
      email: 'Salma@gmail.com',
    });
    expect(component.customers().length).toBe(3);
    expect(component.createdCustomer()?.id).toBe(3);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Salma@gmail.com');
  });

  it('should display an error when loading customers fails', () => {
    authSessionMock.getCustomers.mockReturnValue(
      throwError(() => ({ statusText: 'Service Unavailable' }))
    );

    component.loadCustomers();
    fixture.detectChanges();

    expect(component.errorMessage()).toBe('Service Unavailable');
  });
});
