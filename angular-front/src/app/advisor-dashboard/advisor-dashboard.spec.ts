import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { AdvisorDashboard, formatDurationMs } from './advisor-dashboard';
import { CreditService } from '../services/credit';
import { CreditRequest, Customer } from '../model/credit.model';

describe('AdvisorDashboard', () => {
  let component: AdvisorDashboard;
  let fixture: ComponentFixture<AdvisorDashboard>;
  let creditServiceMock: {
    getAllCreditRequests: ReturnType<typeof vi.fn>;
    getCustomers: ReturnType<typeof vi.fn>;
    acceptCreditRequest: ReturnType<typeof vi.fn>;
    rejectCreditRequest: ReturnType<typeof vi.fn>;
  };

  const mockCustomers: Customer[] = [
    { id: 1, name: 'Mohammed', email: 'Mohammed@gmail.com' },
    { id: 2, name: 'Imane', email: 'Imane@gmail.com' },
  ];

  const mockRequests: CreditRequest[] = [
    {
      id: 'req-accepted-1',
      customerId: 1,
      amount: 15000,
      durationMonths: 24,
      type: 'PERSONAL',
      status: 'ACCEPTED',
      createdAt: '2026-12-10T10:00:00',
      decisionAt: '2026-12-10T12:00:00', // 2 hours
      decisionComment: 'Dossier complet',
    },
    {
      id: 'req-rejected-1',
      customerId: 2,
      amount: 250000,
      durationMonths: 240,
      type: 'MORTGAGE',
      status: 'REJECTED',
      createdAt: '2026-12-15T09:00:00',
      decisionAt: '2026-12-15T15:00:00', // 6 hours
      decisionComment: 'Capacité insuffisante',
    },
    {
      id: 'req-pending-1',
      customerId: 1,
      amount: 8000,
      durationMonths: 12,
      type: 'AUTO',
      status: 'PENDING',
      createdAt: '2026-12-20T14:00:00',
      decisionAt: null,
      decisionComment: null,
    },
  ];

  beforeEach(async () => {
    creditServiceMock = {
      getAllCreditRequests: vi.fn().mockReturnValue(of(mockRequests)),
      getCustomers: vi.fn().mockReturnValue(of(mockCustomers)),
      acceptCreditRequest: vi.fn(),
      rejectCreditRequest: vi.fn(),
    };

    await TestBed.configureTestingModule({
      imports: [AdvisorDashboard],
      providers: [{ provide: CreditService, useValue: creditServiceMock }],
    }).compileComponents();

    fixture = TestBed.createComponent(AdvisorDashboard);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should compute counts and average decision delay for processed requests', () => {
    expect(component.pendingCount()).toBe(1);
    expect(component.acceptedCount()).toBe(1);
    expect(component.rejectedCount()).toBe(1);
    expect(component.processedCount()).toBe(2);

    // Average of 2h and 6h = 4h (14_400_000 ms)
    expect(component.averageDecisionDelayMs()).toBe(4 * 60 * 60 * 1000);
    expect(component.formattedAverageDelay()).toBe('4 h');

    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('[data-testid="kpi-pending"]')?.textContent?.trim()).toBe('1');
    expect(el.querySelector('[data-testid="kpi-accepted"]')?.textContent?.trim()).toBe('1');
    expect(el.querySelector('[data-testid="kpi-rejected"]')?.textContent?.trim()).toBe('1');
    expect(el.querySelector('[data-testid="kpi-average-delay"]')?.textContent?.trim()).toBe('4 h');
  });

  it('should filter by deposit period and recalculate all KPIs', () => {
    component.onDateFromChange('2026-12-14');
    component.onDateToChange('2026-12-20');
    fixture.detectChanges();

    // Excludes req-accepted-1 (2026-12-10); leaves req-rejected-1 (6h) and req-pending-1
    expect(component.totalCount()).toBe(2);
    expect(component.acceptedCount()).toBe(0);
    expect(component.rejectedCount()).toBe(1);
    expect(component.pendingCount()).toBe(1);
    expect(component.formattedAverageDelay()).toBe('6 h');

    // Only pending request in range -> no processed requests -> average delay is '—'
    component.onDateFromChange('2026-12-20');
    fixture.detectChanges();
    expect(component.totalCount()).toBe(1);
    expect(component.processedCount()).toBe(0);
    expect(component.formattedAverageDelay()).toBe('—');
  });

  it('should update KPIs immediately when accepting a pending request', () => {
    const accepted: CreditRequest = {
      ...mockRequests[2],
      status: 'ACCEPTED',
      decisionAt: '2026-12-20T18:00:00', // 4 hours
      decisionComment: 'Validé',
    };
    creditServiceMock.acceptCreditRequest.mockReturnValue(of(accepted));

    component.updateComment('req-pending-1', 'Validé');
    component.acceptRequest(mockRequests[2]);
    fixture.detectChanges();

    expect(creditServiceMock.acceptCreditRequest).toHaveBeenCalledWith('req-pending-1', 'Validé');
    expect(component.pendingCount()).toBe(0);
    expect(component.acceptedCount()).toBe(2);
    expect(component.rejectedCount()).toBe(1);
    // Average of 2h, 6h, 4h = 4h
    expect(component.formattedAverageDelay()).toBe('4 h');
  });

  it('should format durations across seconds, minutes, hours, and days', () => {
    expect(formatDurationMs(null)).toBe('—');
    expect(formatDurationMs(45_000)).toBe('45 s');
    expect(formatDurationMs(5 * 60_000 + 30_000)).toBe('5 min 30 s');
    expect(formatDurationMs(2 * 3_600_000 + 15 * 60_000)).toBe('2 h 15 min');
    expect(formatDurationMs(26 * 3_600_000)).toBe('1 j 2 h');
  });
});
