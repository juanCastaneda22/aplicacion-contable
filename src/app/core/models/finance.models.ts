export type BankCode = 'NEQUI' | 'NU' | 'CAJA_SOCIAL';

export type BankValidationStatus = 'VERIFIED' | 'PENDING_SAMPLES';

export type TransactionDirection = 'CREDIT' | 'DEBIT';

export type TransactionType = 'INCOME' | 'EXPENSE' | 'TRANSFER' | 'REFUND' | 'ADJUSTMENT';

export type TransactionStatus = 'PENDING' | 'CONFIRMED' | 'REVERSED' | 'REJECTED';

export type AccountType = 'SAVINGS' | 'DEPOSIT' | 'CREDIT_CARD';

export type CategoryType = 'INCOME' | 'EXPENSE';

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
  cutoffDate: number;
  currentBalanceMinor: number;
  currency: 'COP';
  archived: boolean;
}

export interface CreateAccount {
  bankCode: BankCode;
  name: string;
  type: AccountType;
  initialBalanceMinor: number;
  cutoffDate: number;
  currency?: 'COP';
}

export interface UpdateAccount {
  id: string;
  bankCode?: BankCode;
  name?: string;
  type?: AccountType;
  initialBalanceMinor?: number;
  cutoffDate?: number;
  archived?: boolean;
}

export interface Category {
  id: string;
  name: string;
  type: CategoryType;
  icon: string;
  color: string;
  isSystem: boolean;
}

export interface CreateCategory {
  name: string;
  type: CategoryType;
  icon: string;
  color: string;
}

export interface UpdateCategory {
  id: string;
  name?: string;
  icon?: string;
  color?: string;
}

export interface TransactionSource {
  id: string;
  sourceType: string;
  sourceIdentifier: string;
  createdAt: number;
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
  bankCode?: BankCode | null;
  accountName?: string | null;
  categoryName?: string | null;
  sources?: TransactionSource[];
}

export interface TransactionFilters {
  bankCode?: BankCode;
  accountId?: string;
  categoryId?: string;
  type?: TransactionType;
  status?: TransactionStatus;
  fromUtcMillis?: number;
  toUtcMillis?: number;
  search?: string;
  includeArchivedAccounts?: boolean;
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
  sourceType?: string;
  sourceIdentifier?: string;
}

export interface UpdateTransaction {
  id: string;
  accountId?: string;
  categoryId?: string;
  direction?: TransactionDirection;
  type?: TransactionType;
  description?: string;
  status?: TransactionStatus;
  amountMinor?: number;
  reference?: string;
  transactionAt?: number;
}

export interface DashboardFilters {
  fromUtcMillis?: number;
  toUtcMillis?: number;
}

export interface MonthlyComparisonPoint {
  monthKey: string;
  label: string;
  incomeMinor: number;
  expenseMinor: number;
}

export interface CategoryExpenseBreakdown {
  categoryId: string;
  categoryName: string;
  color: string;
  amountMinor: number;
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
  accounts: Account[];
  monthlyComparison: MonthlyComparisonPoint[];
  expensesByCategory: CategoryExpenseBreakdown[];
}
