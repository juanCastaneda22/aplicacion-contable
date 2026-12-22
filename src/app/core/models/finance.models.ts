export type BankCode = 'NEQUI' | 'NU' | 'CAJA_SOCIAL';

export type BankValidationStatus = 'VERIFIED' | 'PENDING_SAMPLES';

export type TransactionDirection = 'CREDIT' | 'DEBIT';

export type TransactionType = 'INCOME' | 'EXPENSE' | 'TRANSFER' | 'REFUND' | 'ADJUSTMENT';

export type TransactionStatus = 'PENDING' | 'CONFIRMED' | 'REVERSED' | 'REJECTED';

export type AccountType = 'SAVINGS' | 'DEPOSIT' | 'CREDIT_CARD';

export interface NotificationAccessStatus {
  granted: boolean;
  connected: boolean;
}

export interface BankIntegrationStatus {
  code: BankCode;
  name: string;
  enabled: boolean;
  packageVerified: boolean;
  validationStatus: BankValidationStatus;
}

export interface IntegrationStatus {
  banks: BankIntegrationStatus[];
}

export interface Account {
  id: string;
  bankCode: BankCode;
  name: string;
  type: AccountType;
  initialBalanceMinor: number;
  currentBalanceMinor: number;
  currency: 'COP';
  archived: boolean;
}

export interface Transaction {
  id: string;
  accountId: string;
  categoryId: string | null;
  direction: TransactionDirection;
  type: TransactionType;
  amountMinor: number;
  currency: 'COP';
  description: string;
  reference: string | null;
  transactionAt: number;
  status: TransactionStatus;
  createdAt: number;
  updatedAt: number;
}

export interface TransactionFilters {
  accountId?: string;
  categoryId?: string;
  type?: TransactionType;
  status?: TransactionStatus;
  fromUtcMillis?: number;
  toUtcMillis?: number;
  search?: string;
}

export interface CreateTransaction {
  accountId: string;
  categoryId?: string;
  direction: TransactionDirection;
  type: TransactionType;
  amountMinor: number;
  currency?: 'COP';
  description: string;
  reference?: string;
  transactionAt: number;
  status?: TransactionStatus;
}

export interface UpdateTransaction {
  id: string;
  categoryId?: string;
  description?: string;
  status?: TransactionStatus;
  amountMinor?: number;
  reference?: string;
}

export interface DashboardFilters {
  fromUtcMillis?: number;
  toUtcMillis?: number;
}

export interface DashboardSummary {
  availableCashMinor: number;
  totalDebtMinor: number;
  incomeMinor: number;
  expenseMinor: number;
  netFlowMinor: number;
  savingsRatePercent: number;
  assetsMinor: number;
  liabilitiesMinor: number;
  netWorthMinor: number;
  balanceLabel: string;
}
