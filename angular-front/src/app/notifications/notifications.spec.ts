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
  let advisorMode = false;

  const currentCustomerSignal = signal<Customer | null>({
    id: 1,
    name: 'Mohammed',
    email: 'Mohammed@gmail.com',
  });

  let notificationServiceMock: {
    getCustomerNotifications: ReturnType<typeof vi.fn>;
    getAdvisorNotifications: ReturnType<typeof vi.fn>;
    markAsRead: ReturnType<typeof vi.fn>;
    markAllAsRead: ReturnType<typeof vi.fn>;
    markAllAdvisorNotificationsAsRead: ReturnType<typeof vi.fn>;
  };

  let authSessionMock: {
    currentCustomer: ReturnType<typeof signal<Customer | null>>;
    isAdvisor: () => boolean;
  };

  const clientDecisionNotifications: CreditNotification[] = [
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
      message: 'Votre demande de crédit req-1 (15000 MAD sur 24 mois) a été acceptée par un conseiller.',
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
      message: 'Votre demande de crédit req-2 (50000 MAD sur 12 mois) a été refusée par un conseiller.',
      decisionComment: 'Plafond dépassé',
      decisionAt: '2026-12-20T22:05:00',
      createdAt: '2026-12-20T22:05:01',
      read: true,
      readAt: '2026-12-20T22:06:00',
    },
  ];

  const advisorCreationNotifications: CreditNotification[] = [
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
      title: 'Nouvelle demande de crédit',
      message: 'Le client #1 a soumis la demande de crédit req-1 (15000 MAD sur 24 mois) via ANGULAR. Elle est en attente de traitement.',
      decisionComment: null,
      decisionAt: null,
      createdAt: '2026-12-20T22:09:00',
      read: false,
      readAt: null,
    },
  ];

  beforeEach(async () => {
    advisorMode = false;
    notificationServiceMock = {
      getCustomerNotifications: vi.fn().mockReturnValue(of(clientDecisionNotifications)),
      getAdvisorNotifications: vi.fn().mockReturnValue(of(advisorCreationNotifications)),
      markAsRead: vi.fn().mockReturnValue(
        of({ ...clientDecisionNotifications[0], read: true, readAt: '2026-12-20T22:12:00' })
      ),
      markAllAsRead: vi.fn().mockReturnValue(of(void 0)),
      markAllAdvisorNotificationsAsRead: vi.fn().mockReturnValue(of(void 0)),
    };

    authSessionMock = {
      currentCustomer: currentCustomerSignal,
      isAdvisor: () => advisorMode,
    };

    await TestBed.configureTestingModule({
      imports: [Notifications],
      providers: [
        { provide: NotificationApiService, useValue: notificationServiceMock },
        { provide: AuthSessionService, useValue: authSessionMock },
      ],
    }).compileComponents();
  });

  async function createComponent(): Promise<void> {
    fixture = TestBed.createComponent(Notifications);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('should load only decision notifications for the connected client', async () => {
    await createComponent();
    expect(notificationServiceMock.getCustomerNotifications).toHaveBeenCalledWith(1);
    expect(notificationServiceMock.getAdvisorNotifications).not.toHaveBeenCalled();
    expect(component.notifications().length).toBe(2);
    expect(component.unreadCount()).toBe(1);
    expect(component.acceptedCount()).toBe(1);
    expect(component.rejectedCount()).toBe(1);

    const content = (fixture.nativeElement as HTMLElement).textContent;
    expect(content).toContain('Mes notifications de crédit');
    expect(content).toContain('Demande de crédit acceptée');
    expect(content).toContain('Demande de crédit refusée');
  });

  it('should filter client notifications by decision status', async () => {
    await createComponent();
    component.activeFilter.set('ACCEPTED');
    expect(component.filteredNotifications().length).toBe(1);
    expect(component.filteredNotifications()[0].id).toBe('notif-1');
  });

  it('should mark a client notification as read', async () => {
    await createComponent();
    component.markAsRead(clientDecisionNotifications[0]);
    fixture.detectChanges();

    expect(notificationServiceMock.markAsRead).toHaveBeenCalledWith('notif-1');
    expect(component.unreadCount()).toBe(0);
  });

  it('should mark all client notifications as read', async () => {
    await createComponent();
    component.markAllAsRead();
    fixture.detectChanges();

    expect(notificationServiceMock.markAllAsRead).toHaveBeenCalledWith(1);
    expect(notificationServiceMock.markAllAdvisorNotificationsAsRead).not.toHaveBeenCalled();
    expect(component.unreadCount()).toBe(0);
  });

  it('should load new credit request notifications for the advisor', async () => {
    advisorMode = true;
    await createComponent();

    expect(notificationServiceMock.getAdvisorNotifications).toHaveBeenCalled();
    expect(notificationServiceMock.getCustomerNotifications).not.toHaveBeenCalled();
    expect(component.notifications().length).toBe(1);
    expect(component.notifications()[0].title).toBe('Nouvelle demande de crédit');
    expect(component.createdCount()).toBe(1);
    expect(component.unreadCount()).toBe(1);

    const content = (fixture.nativeElement as HTMLElement).textContent;
    expect(content).toContain('Nouvelles demandes de crédit');
    expect(content).toContain('Nouvelle demande de crédit');
    expect(content).toContain('client #1');
  });

  it('should mark all advisor notifications as read', async () => {
    advisorMode = true;
    await createComponent();

    component.markAllAsRead();
    fixture.detectChanges();

    expect(notificationServiceMock.markAllAdvisorNotificationsAsRead).toHaveBeenCalled();
    expect(notificationServiceMock.markAllAsRead).not.toHaveBeenCalled();
    expect(component.unreadCount()).toBe(0);
  });
});
