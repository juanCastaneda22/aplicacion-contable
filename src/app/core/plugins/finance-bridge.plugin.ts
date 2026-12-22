import { PluginListenerHandle, WebPlugin, registerPlugin } from '@capacitor/core';
import {
  Account,
  BankCode,
  Category,
  CategoryExpenseBreakdown,
  CategoryType,
  CreateAccount,
  CreateCategory,
  CreateTransaction,
  DashboardFilters,
  DashboardSummary,
  IntegrationStatus,
  MonthlyComparisonPoint,
  NotificationAccessStatus,
  Transaction,
  TransactionFilters,
  UpdateAccount,
  UpdateCategory,
  UpdateTransaction,
} from '../models/finance.models';

export interface FinanceBridgePlugin {
  getNotificationAccessStatus(): Promise<NotificationAccessStatus>;
  openNotificationSettings(): Promise<void>;
  getIntegrationStatus(): Promise<IntegrationStatus>;
  setEnabledBanks(options: { banks: BankCode[] }): Promise<IntegrationStatus>;

  getAccounts(options?: { includeArchived?: boolean }): Promise<{ accounts: Account[] }>;
  createAccount(account: CreateAccount): Promise<Account>;
  updateAccount(account: UpdateAccount): Promise<Account>;
  archiveAccount(options: { id: string; archived: boolean }): Promise<Account>;

  getCategories(options?: { type?: CategoryType }): Promise<{ categories: Category[] }>;
  createCategory(category: CreateCategory): Promise<Category>;
  updateCategory(category: UpdateCategory): Promise<Category>;

  getTransactions(filters: TransactionFilters): Promise<{ transactions: Transaction[] }>;
  createTransaction(transaction: CreateTransaction): Promise<Transaction>;
  updateTransaction(transaction: UpdateTransaction): Promise<Transaction>;
  voidTransaction(options: { id: string }): Promise<Transaction>;

  getDashboard(filters: DashboardFilters): Promise<DashboardSummary>;

  addListener(
    eventName: 'transactionsChanged',
    listener: () => void,
  ): Promise<PluginListenerHandle>;
}

const DEFAULT_CATEGORIES: Category[] = [
  { id: 'inc-salario', name: 'Salario', type: 'INCOME', icon: 'cash-outline', color: '#15803d', isSystem: true },
  { id: 'inc-adicionales', name: 'Ingresos adicionales', type: 'INCOME', icon: 'add-circle-outline', color: '#0d9488', isSystem: true },
  { id: 'inc-rendimientos', name: 'Rendimientos', type: 'INCOME', icon: 'trending-up-outline', color: '#0284c7', isSystem: true },
  { id: 'inc-ventas', name: 'Ventas', type: 'INCOME', icon: 'storefront-outline', color: '#7c3aed', isSystem: true },
  { id: 'inc-regalos', name: 'Regalos', type: 'INCOME', icon: 'gift-outline', color: '#db2777', isSystem: true },
  { id: 'inc-otros', name: 'Otros ingresos', type: 'INCOME', icon: 'wallet-outline', color: '#475569', isSystem: true },
  { id: 'exp-alimentacion', name: 'Alimentación', type: 'EXPENSE', icon: 'restaurant-outline', color: '#ea580c', isSystem: true },
  { id: 'exp-transporte', name: 'Transporte', type: 'EXPENSE', icon: 'car-outline', color: '#2563eb', isSystem: true },
  { id: 'exp-vivienda', name: 'Vivienda', type: 'EXPENSE', icon: 'home-outline', color: '#7c3aed', isSystem: true },
  { id: 'exp-servicios', name: 'Servicios', type: 'EXPENSE', icon: 'flash-outline', color: '#ca8a04', isSystem: true },
  { id: 'exp-salud', name: 'Salud', type: 'EXPENSE', icon: 'medkit-outline', color: '#dc2626', isSystem: true },
  { id: 'exp-educacion', name: 'Educación', type: 'EXPENSE', icon: 'school-outline', color: '#0891b2', isSystem: true },
  { id: 'exp-entretenimiento', name: 'Entretenimiento', type: 'EXPENSE', icon: 'game-controller-outline', color: '#c026d3', isSystem: true },
  { id: 'exp-suscripciones', name: 'Suscripciones', type: 'EXPENSE', icon: 'repeat-outline', color: '#4f46e5', isSystem: true },
  { id: 'exp-compras', name: 'Compras', type: 'EXPENSE', icon: 'bag-handle-outline', color: '#be185d', isSystem: true },
  { id: 'exp-otros', name: 'Otros gastos', type: 'EXPENSE', icon: 'ellipsis-horizontal-circle-outline', color: '#64748b', isSystem: true },
];

function makeId(): string {
  return typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
    ? crypto.randomUUID()
    : `id-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
}

/**
 * Stateful in-memory web fallback for browser development and automated tests.
 * Native Android builds always use Kotlin Room + SQLCipher + Android Keystore.
 */
export class FinanceBridgeWeb extends WebPlugin implements FinanceBridgePlugin {
  private enabledBanks: Set<BankCode> = new Set(['NEQUI', 'NU', 'CAJA_SOCIAL']);
  private accounts: Account[] = [];
  private categories: Category[] = DEFAULT_CATEGORIES.map((c) => ({ ...c }));
  private transactions: Transaction[] = [];

  async getNotificationAccessStatus(): Promise<NotificationAccessStatus> {
    return { granted: false, connected: false };
  }

  async openNotificationSettings(): Promise<void> {}

  async getIntegrationStatus(): Promise<IntegrationStatus> {
    return {
      banks: [
        { code: 'NEQUI', name: 'Nequi', enabled: this.enabledBanks.has('NEQUI'), packageVerified: false, validationStatus: 'PENDING_SAMPLES' },
        { code: 'NU', name: 'Nu', enabled: this.enabledBanks.has('NU'), packageVerified: false, validationStatus: 'PENDING_SAMPLES' },
        { code: 'CAJA_SOCIAL', name: 'Banco Caja Social', enabled: this.enabledBanks.has('CAJA_SOCIAL'), packageVerified: false, validationStatus: 'PENDING_SAMPLES' },
      ],
    };
  }

  async setEnabledBanks(options: { banks: BankCode[] }): Promise<IntegrationStatus> {
    this.enabledBanks = new Set(options.banks);
    return this.getIntegrationStatus();
  }

  async getAccounts(options?: { includeArchived?: boolean }): Promise<{ accounts: Account[] }> {
    const includeArchived = options?.includeArchived ?? false;
    const list = this.accounts
      .filter((a) => includeArchived || !a.archived)
      .map((a) => ({ ...a, currentBalanceMinor: this.computeBalance(a) }))
      .sort((a, b) => a.name.localeCompare(b.name));
    return { accounts: list };
  }

  async createAccount(input: CreateAccount): Promise<Account> {
    const acc: Account = {
      id: makeId(),
      bankCode: input.bankCode,
      name: input.name.trim(),
      type: input.type,
      initialBalanceMinor: Math.trunc(input.initialBalanceMinor),
      cutoffDate: input.cutoffDate,
      currentBalanceMinor: Math.trunc(input.initialBalanceMinor),
      currency: 'COP',
      archived: false,
    };
    this.accounts.push(acc);
    this.notifyListeners('transactionsChanged', {});
    return { ...acc };
  }

  async updateAccount(input: UpdateAccount): Promise<Account> {
    const idx = this.accounts.findIndex((a) => a.id === input.id);
    if (idx === -1) throw new Error('Account not found');
    const current = this.accounts[idx];
    const updated: Account = {
      ...current,
      bankCode: input.bankCode ?? current.bankCode,
      name: input.name?.trim() ?? current.name,
      type: input.type ?? current.type,
      initialBalanceMinor:
        input.initialBalanceMinor !== undefined ? Math.trunc(input.initialBalanceMinor) : current.initialBalanceMinor,
      cutoffDate: input.cutoffDate ?? current.cutoffDate,
      archived: input.archived ?? current.archived,
    };
    this.accounts[idx] = updated;
    this.notifyListeners('transactionsChanged', {});
    return { ...updated, currentBalanceMinor: this.computeBalance(updated) };
  }

  async archiveAccount(options: { id: string; archived: boolean }): Promise<Account> {
    return this.updateAccount({ id: options.id, archived: options.archived });
  }

  async getCategories(options?: { type?: CategoryType }): Promise<{ categories: Category[] }> {
    const list = this.categories
      .filter((c) => !options?.type || c.type === options.type)
      .sort((a, b) => a.name.localeCompare(b.name));
    return { categories: list.map((c) => ({ ...c })) };
  }

  async createCategory(input: CreateCategory): Promise<Category> {
    const cat: Category = {
      id: makeId(),
      name: input.name.trim(),
      type: input.type,
      icon: input.icon.trim(),
      color: input.color.trim(),
      isSystem: false,
    };
    this.categories.push(cat);
    this.notifyListeners('transactionsChanged', {});
    return { ...cat };
  }

  async updateCategory(input: UpdateCategory): Promise<Category> {
    const idx = this.categories.findIndex((c) => c.id === input.id);
    if (idx === -1) throw new Error('Category not found');
    const current = this.categories[idx];
    const updated: Category = {
      ...current,
      name: input.name?.trim() ?? current.name,
      icon: input.icon?.trim() ?? current.icon,
      color: input.color?.trim() ?? current.color,
    };
    this.categories[idx] = updated;
    this.notifyListeners('transactionsChanged', {});
    return { ...updated };
  }

  async getTransactions(filters: TransactionFilters): Promise<{ transactions: Transaction[] }> {
    const accMap = new Map(this.accounts.map((a) => [a.id, a]));
    const catMap = new Map(this.categories.map((c) => [c.id, c]));
    const search = filters.search?.trim().toLowerCase();

    const list = this.transactions
      .filter((tx) => {
        const acc = accMap.get(tx.accountId);
        if (!filters.includeArchivedAccounts && acc?.archived) return false;
        if (filters.bankCode && acc?.bankCode !== filters.bankCode) return false;
        if (filters.accountId && tx.accountId !== filters.accountId) return false;
        if (filters.categoryId && tx.categoryId !== filters.categoryId) return false;
        if (filters.type && tx.type !== filters.type) return false;
        if (filters.status && tx.status !== filters.status) return false;
        if (filters.fromUtcMillis !== undefined && tx.transactionAt < filters.fromUtcMillis) return false;
        if (filters.toUtcMillis !== undefined && tx.transactionAt > filters.toUtcMillis) return false;
        if (search && !tx.description.toLowerCase().includes(search)) return false;
        return true;
      })
      .sort((a, b) => b.transactionAt - a.transactionAt)
      .map((tx) => {
        const acc = accMap.get(tx.accountId);
        const cat = tx.categoryId ? catMap.get(tx.categoryId) : undefined;
        return {
          ...tx,
          bankCode: acc?.bankCode ?? null,
          accountName: acc?.name ?? null,
          categoryName: cat?.name ?? null,
        };
      });

    return { transactions: list };
  }

  async createTransaction(input: CreateTransaction): Promise<Transaction> {
    if (input.amountMinor <= 0) throw new Error('amountMinor must be greater than 0');
    const now = Date.now();
    const id = makeId();
    const tx: Transaction = {
      id,
      accountId: input.accountId,
      categoryId: input.categoryId ?? null,
      direction: input.direction,
      type: input.type,
      amountMinor: Math.trunc(input.amountMinor),
      currency: 'COP',
      description: input.description.trim(),
      reference: input.reference?.trim() || null,
      transactionAt: input.transactionAt,
      status: input.status ?? 'CONFIRMED',
      createdAt: now,
      updatedAt: now,
      sources: [
        {
          id: makeId(),
          sourceType: input.sourceType ?? 'MANUAL',
          sourceIdentifier: input.sourceIdentifier ?? id,
          createdAt: now,
        },
      ],
    };
    this.transactions.push(tx);
    this.notifyListeners('transactionsChanged', {});
    return { ...tx };
  }

  async updateTransaction(input: UpdateTransaction): Promise<Transaction> {
    const idx = this.transactions.findIndex((t) => t.id === input.id);
    if (idx === -1) throw new Error('Transaction not found');
    const current = this.transactions[idx];
    const updated: Transaction = {
      ...current,
      accountId: input.accountId ?? current.accountId,
      categoryId: input.categoryId !== undefined ? input.categoryId || null : current.categoryId,
      direction: input.direction ?? current.direction,
      type: input.type ?? current.type,
      description: input.description?.trim() ?? current.description,
      status: input.status ?? current.status,
      amountMinor: input.amountMinor !== undefined ? Math.trunc(input.amountMinor) : current.amountMinor,
      reference: input.reference !== undefined ? input.reference?.trim() || null : current.reference,
      transactionAt: input.transactionAt ?? current.transactionAt,
      updatedAt: Date.now(),
    };
    this.transactions[idx] = updated;
    this.notifyListeners('transactionsChanged', {});
    return { ...updated };
  }

  async voidTransaction(options: { id: string }): Promise<Transaction> {
    return this.updateTransaction({ id: options.id, status: 'REVERSED' });
  }

  async getDashboard(filters: DashboardFilters): Promise<DashboardSummary> {
    const activeAccounts = this.accounts
      .filter((a) => !a.archived)
      .map((a) => ({ ...a, currentBalanceMinor: this.computeBalance(a) }));

    const availableCashMinor = activeAccounts
      .filter((a) => a.type !== 'CREDIT_CARD')
      .reduce((acc, a) => acc + a.currentBalanceMinor, 0);
    const totalDebtMinor = activeAccounts
      .filter((a) => a.type === 'CREDIT_CARD')
      .reduce((acc, a) => acc + Math.max(0, a.currentBalanceMinor), 0);

    const confirmed = this.transactions.filter(
      (t) =>
        t.status === 'CONFIRMED' &&
        (filters.fromUtcMillis === undefined || t.transactionAt >= filters.fromUtcMillis) &&
        (filters.toUtcMillis === undefined || t.transactionAt <= filters.toUtcMillis),
    );

    const incomeMinor = confirmed
      .filter((t) => t.type === 'INCOME')
      .reduce((sum, t) => sum + t.amountMinor, 0);
    const grossExpense = confirmed
      .filter((t) => t.type === 'EXPENSE')
      .reduce((sum, t) => sum + t.amountMinor, 0);
    const refunds = confirmed
      .filter((t) => t.type === 'REFUND')
      .reduce((sum, t) => sum + t.amountMinor, 0);
    const expenseMinor = Math.max(0, grossExpense - refunds);
    const netFlowMinor = incomeMinor - expenseMinor;
    const savingsRatePercent = incomeMinor > 0 ? (netFlowMinor * 100) / incomeMinor : 0;

    const catMap = new Map(this.categories.map((c) => [c.id, c]));
    const catTotals = new Map<string, number>();
    for (const tx of confirmed) {
      const key = tx.categoryId ?? 'uncategorized';
      if (tx.type === 'EXPENSE') catTotals.set(key, (catTotals.get(key) ?? 0) + tx.amountMinor);
      if (tx.type === 'REFUND') catTotals.set(key, (catTotals.get(key) ?? 0) - tx.amountMinor);
    }
    const expensesByCategory: CategoryExpenseBreakdown[] = [...catTotals.entries()]
      .filter(([, amount]) => amount > 0)
      .map(([categoryId, amountMinor]) => {
        const cat = catMap.get(categoryId);
        return {
          categoryId,
          categoryName: cat?.name ?? 'Sin categoría',
          color: cat?.color ?? '#64748b',
          amountMinor,
        };
      })
      .sort((a, b) => b.amountMinor - a.amountMinor);

    const monthlyComparison: MonthlyComparisonPoint[] = [];
    const anchor = new Date(filters.toUtcMillis ?? Date.now());
    for (let i = 5; i >= 0; i--) {
      const d = new Date(Date.UTC(anchor.getUTCFullYear(), anchor.getUTCMonth() - i, 1));
      const monthKey = `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}`;
      const label = d.toLocaleString('es-CO', { month: 'short', timeZone: 'America/Bogota' });
      const mTxs = this.transactions.filter((t) => {
        if (t.status !== 'CONFIRMED') return false;
        const td = new Date(t.transactionAt);
        return `${td.getUTCFullYear()}-${String(td.getUTCMonth() + 1).padStart(2, '0')}` === monthKey;
      });
      const inc = mTxs.filter((t) => t.type === 'INCOME').reduce((s, t) => s + t.amountMinor, 0);
      const exp = Math.max(
        0,
        mTxs.filter((t) => t.type === 'EXPENSE').reduce((s, t) => s + t.amountMinor, 0) -
          mTxs.filter((t) => t.type === 'REFUND').reduce((s, t) => s + t.amountMinor, 0),
      );
      monthlyComparison.push({ monthKey, label, incomeMinor: inc, expenseMinor: exp });
    }

    return {
      availableCashMinor,
      totalDebtMinor,
      incomeMinor,
      expenseMinor,
      netFlowMinor,
      savingsRatePercent,
      assetsMinor: availableCashMinor,
      liabilitiesMinor: totalDebtMinor,
      netWorthMinor: availableCashMinor - totalDebtMinor,
      balanceLabel: 'Saldo registrado',
      accounts: activeAccounts,
      monthlyComparison,
      expensesByCategory,
    };
  }

  private computeBalance(account: Account): number {
    const eligible = this.transactions.filter(
      (t) =>
        t.accountId === account.id &&
        t.status === 'CONFIRMED' &&
        t.transactionAt >= account.cutoffDate,
    );
    const credits = eligible
      .filter((t) => t.direction === 'CREDIT')
      .reduce((s, t) => s + t.amountMinor, 0);
    const debits = eligible
      .filter((t) => t.direction === 'DEBIT')
      .reduce((s, t) => s + t.amountMinor, 0);

    return account.type === 'CREDIT_CARD'
      ? account.initialBalanceMinor + debits - credits
      : account.initialBalanceMinor + credits - debits;
  }
}

export const FinanceBridge = registerPlugin<FinanceBridgePlugin>('FinanceBridge', {
  web: () => new FinanceBridgeWeb(),
});
