export type CreditStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED';

export type CreditType = 'PERSONAL' | 'MORTGAGE' | 'AUTO';

export interface Customer {
  id: number;
  name: string;
  email: string;
}

export interface CreateCreditRequestPayload {
  customerId: number;
  amount: number;
  durationMonths: number;
  type: CreditType | string;
}

export interface CreditRequest {
  id: string;
  customerId: number;
  amount: number;
  durationMonths: number;
  type: string;
  status: CreditStatus;
  createdAt: string;
  decisionAt?: string | null;
  decisionComment?: string | null;
}
