import { PluginListenerHandle, WebPlugin, registerPlugin } from '@capacitor/core';
import {
  Account,
  BankCode,
  CreateTransaction,
  DashboardFilters,
  DashboardSummary,
  IntegrationStatus,
  NotificationAccessStatus,
  Transaction,
  TransactionFilters,
  UpdateTransaction,
} from '../models/finance.models';

export interface FinanceBridgePlugin {
  getNotificationAccessStatus(): Promise<NotificationAccessStatus>;
  openNotificationSettings(): Promise<void>;
  getIntegrationStatus(): Promise<IntegrationStatus>;
  setEnabledBanks(options: { banks: BankCode[] }): Promise<IntegrationStatus>;
  getTransactions(filters: TransactionFilters): Promise<{ transactions: Transaction[] }>;
  getAccounts(): Promise<{ accounts: Account[] }>;
  getDashboard(filters: DashboardFilters): Promise<DashboardSummary>;
  createTransaction(transaction: CreateTransaction): Promise<Transaction>;
  updateTransaction(transaction: UpdateTransaction): Promise<Transaction>;
  addListener(
    eventName: 'transactionsChanged',
    listener: () => void,
  ): Promise<PluginListenerHandle>;
}

/**
 * Safe web fallback for browser development and automated tests.
 * Native persistence and notification capture run only on Android via Kotlin.
 */
class FinanceBridgeWeb extends WebPlugin implements FinanceBridgePlugin {
  private enabledBanks: Set<BankCode> = new Set(['NEQUI', 'NU', 'CAJA_SOCIAL']);

  async getNotificationAccessStatus(): Promise<NotificationAccessStatus> {
    return { granted: false, connected: false };
  }

  async openNotificationSettings(): Promise<void> {
    // No-op on web platform.
  }

  async getIntegrationStatus(): Promise<IntegrationStatus> {
    return {
      banks: [
        {
          code: 'NEQUI',
          name: 'Nequi',
          enabled: this.enabledBanks.has('NEQUI'),
          packageVerified: false,
          validationStatus: 'PENDING_SAMPLES',
        },
        {
          code: 'NU',
          name: 'Nu',
          enabled: this.enabledBanks.has('NU'),
          packageVerified: false,
          validationStatus: 'PENDING_SAMPLES',
        },
        {
          code: 'CAJA_SOCIAL',
          name: 'Banco Caja Social',
          enabled: this.enabledBanks.has('CAJA_SOCIAL'),
          packageVerified: false,
          validationStatus: 'PENDING_SAMPLES',
        },
      ],
    };
  }

  async setEnabledBanks(options: { banks: BankCode[] }): Promise<IntegrationStatus> {
    this.enabledBanks = new Set(options.banks);
    return this.getIntegrationStatus();
  }

  async getTransactions(_filters: TransactionFilters): Promise<{ transactions: Transaction[] }> {
    return { transactions: [] };
  }

  async getAccounts(): Promise<{ accounts: Account[] }> {
    return { accounts: [] };
  }

  async getDashboard(_filters: DashboardFilters): Promise<DashboardSummary> {
    return {
      availableCashMinor: 0,
      totalDebtMinor: 0,
      incomeMinor: 0,
      expenseMinor: 0,
      netFlowMinor: 0,
      savingsRatePercent: 0,
      assetsMinor: 0,
      liabilitiesMinor: 0,
      netWorthMinor: 0,
      balanceLabel: 'Saldo registrado',
    };
  }

  async createTransaction(_transaction: CreateTransaction): Promise<Transaction> {
    throw new Error('Native FinanceBridge is required to persist transactions.');
  }

  async updateTransaction(_transaction: UpdateTransaction): Promise<Transaction> {
    throw new Error('Native FinanceBridge is required to update transactions.');
  }
}

export const FinanceBridge = registerPlugin<FinanceBridgePlugin>('FinanceBridge', {
  web: () => new FinanceBridgeWeb(),
});
