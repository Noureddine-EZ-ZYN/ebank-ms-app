import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { Notifications } from './notifications';
import { AuthSessionService } from '../services/auth-session';
import { NotificationApiService } from '../services/notification';
import { Customer } from '../model/credit.model';
import { CreditNotification } from '../model/notification.model';

describe('Notifications', () => {
  let component: Notifications;
  let fixture: ComponentFixture<Notifications>;
  const currentCustomerSignal = signal<Customer | null>({
    id: 1,
    name: 'Mohammed',
    email: 'Mohammed@gmail.com',
  });

  let notificationServiceMock: {
    getCustomerNotifications: ReturnType<typeof vi.fn>;
    markAsRead: ReturnType<typeof vi.fn>;
    markAllAsRead: ReturnType<typeof vi.fn>;
  };

  let authSessionMock: {
    currentCustomer: ReturnType<typeof signal<Customer | null>>;
    getCustomers: ReturnType<typeof vi.fn>;
    login: ReturnType<typeof vi.fn>;
  };

  const mockNotifications: CreditNotification[] = [
    {
      id: 'notif-0',
      eventId: 'evt-0',
      creditRequestId: 'req-1',
      customerId: 1,
      eventType: 'CREDIT_CREATED',
      decisionStatus: 'PENDING',
      amount: 15000,
      durationMonths: 24,
      creditType: 'PERSONAL',
      channel: 'ANGULAR',
      title: 'Demande de crédit créée',
      message: 'Votre demande de crédit req-1 a été créée via ANGULAR et est en attente de décision.',
      decisionComment: null,
      decisionAt: null,
      createdAt: '2026-12-20T22:09:00',
      read: false,
      readAt: null,
    },
    {
      id: 'notif-1',
      eventId: 'evt-1',
      creditRequestId: 'req-1',
      customerId: 1,
      eventType: 'CREDIT_ACCEPTED',
      decisionStatus: 'ACCEPTED',
      amount: 15000,
      durationMonths: 24,
      creditType: 'PERSONAL',
      title: 'Demande de crédit acceptée',
      message: 'Votre demande de crédit req-1 a été acceptée par un conseiller.',
      decisionComment: 'Validé',
      decisionAt: '2026-12-20T22:10:00',
      createdAt: '2026-12-20T22:10:01',
      read: false,
      readAt: null,
    },
    {
      id: 'notif-2',
      eventId: 'evt-2',
      creditRequestId: 'req-2',
      customerId: 1,
      eventType: 'CREDIT_REJECTED',
      decisionStatus: 'REJECTED',
      amount: 50000,
      durationMonths: 12,
      creditType: 'AUTO',
      title: 'Demande de crédit refusée',
      message: 'Votre demande de crédit req-2 a été refusée par un conseiller.',
      decisionComment: 'Plafond dépassé',
      decisionAt: '2026-12-20T22:05:00',
      createdAt: '2026-12-20T22:05:01',
      read: true,
      readAt: '2026-12-20T22:06:00',
    },
  ];

  beforeEach(async () => {
    notificationServiceMock = {
      getCustomerNotifications: vi.fn().mockReturnValue(of(mockNotifications)),
      markAsRead: vi.fn().mockReturnValue(
        of({ ...mockNotifications[0], read: true, readAt: '2026-12-20T22:12:00' })
      ),
      markAllAsRead: vi.fn().mockReturnValue(of(void 0)),
    };

    authSessionMock = {
      currentCustomer: currentCustomerSignal,
      getCustomers: vi.fn().mockReturnValue(
        of([{ id: 1, name: 'Mohammed', email: 'Mohammed@gmail.com' }])
      ),
      login: vi.fn((c: Customer) => currentCustomerSignal.set(c)),
    };

    await TestBed.configureTestingModule({
      imports: [Notifications],
      providers: [
        { provide: NotificationApiService, useValue: notificationServiceMock },
        { provide: AuthSessionService, useValue: authSessionMock },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(Notifications);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should load creation and decision notifications for the connected customer', () => {
    expect(notificationServiceMock.getCustomerNotifications).toHaveBeenCalledWith(1);
    expect(component.notifications().length).toBe(3);
    expect(component.unreadCount()).toBe(2);
    expect(component.createdCount()).toBe(1);
    expect(component.acceptedCount()).toBe(1);
    expect(component.rejectedCount()).toBe(1);

    const content = (fixture.nativeElement as HTMLElement).textContent;
    expect(content).toContain('Demande de crédit créée');
    expect(content).toContain('Demande de crédit acceptée');
  });

  it('should filter by created notifications', () => {
    component.activeFilter.set('PENDING');
    expect(component.filteredNotifications().length).toBe(1);
    expect(component.filteredNotifications()[0].id).toBe('notif-0');
  });

  it('should mark a notification as read', () => {
    component.markAsRead(mockNotifications[0]);
    fixture.detectChanges();

    expect(notificationServiceMock.markAsRead).toHaveBeenCalledWith('notif-0');
    expect(component.unreadCount()).toBe(1);
  });

  it('should mark all notifications as read', () => {
    component.markAllAsRead();
    fixture.detectChanges();

    expect(notificationServiceMock.markAllAsRead).toHaveBeenCalledWith(1);
    expect(component.unreadCount()).toBe(0);
  });
});
