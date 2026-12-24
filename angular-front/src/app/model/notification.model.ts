export type DecisionStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED';

export interface CreditNotification {
  id: string;
  eventId: string;
  creditRequestId: string;
  customerId: number;
  eventType: string;
  decisionStatus: DecisionStatus | string;
  amount: number | null;
  durationMonths: number | null;
  creditType: string | null;
  channel?: string | null;
  title: string;
  message: string;
  decisionComment: string | null;
  decisionAt: string | null;
  createdAt: string;
  read: boolean;
  readAt: string | null;
}

export interface UnreadCountResponse {
  unreadCount: number;
}
