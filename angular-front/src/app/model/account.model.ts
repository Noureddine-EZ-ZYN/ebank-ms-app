export type AccountType = 'CURRENT-ACCOUNT' | 'SAVING-ACCOUNT';

export interface Account {
  id?: string;
  balance?: number;
  createdAt?: string;
  type?: AccountType | string;
  customerId?: number;
}

export interface CreateAccountPayload {
  balance: number;
  type: AccountType | string;
  customerId: number;
}

export enum RequestStatus {
  SUCCESS = 0,
  ERROR = 1,
}

export interface AccountListState {
  accounts: Account[];
  status?: RequestStatus;
  errorMessage?: string;
}
