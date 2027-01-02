import { Injectable, InjectionToken, inject, signal } from '@angular/core';
import { Subject } from 'rxjs';
import {
  Account,
  AnnualIncomeTaxSummary,
  AppSecuritySettings,
  BankCode,
  BankIntegrationStatus,
  CajaSocialSmsConfig,
  CaptureHealthStatus,
  Category,
  CategoryType,
  ClassificationRule,
  CreateAccount,
  CreateCategory,
  CreateClassificationRule,
  CreateTransaction,
  DashboardFilters,
  DashboardSummary,
  ExportBackupResult,
  GoogleWalletConfig,
  ImportBackupResult,
  ImportHistoryRecord,
  IntegrationStatus,
  LocalAiStatus,
  NotificationAccessStatus,
  PendingNotificationEvent,
  ReconciliationPreview,
  ReconciliationRecord,
  ResolvePendingNotificationInput,
  ResolvePendingNotificationResult,
  SampleCaptureStatus,
  StatementImportInput,
  StatementImportPreview,
  SuggestedTransfer,
  Transaction,
  TransactionFilters,
  UpdateAccount,
  UpdateCategory,
  UpdateClassificationRule,
  UpdateLocalAiSettingsInput,
  UpdateTransaction,
} from '../models/finance.models';
import { FinanceBridge, FinanceBridgePlugin } from '../plugins/finance-bridge.plugin';

export const FINANCE_BRIDGE_TOKEN = new InjectionToken<FinanceBridgePlugin>('FINANCE_BRIDGE_TOKEN', {
  providedIn: 'root',
  factory: () => FinanceBridge,
});

@Injectable({ providedIn: 'root' })
export class FinanceBridgeService {
  private readonly bridge = inject(FINANCE_BRIDGE_TOKEN);
  private readonly transactionsChangedSubject = new Subject<void>();
  private readonly openPendingEventSubject = new Subject<string>();
  private readonly backPressedSubject = new Subject<void>();
  private listenerInitialized = false;
  private listenerInitPromise: Promise<void> | null = null;

  readonly accessStatus = signal<NotificationAccessStatus>({ granted: false, connected: false });
  readonly integrationStatus = signal<IntegrationStatus>({ banks: [] });
  readonly loading = signal<boolean>(false);
  readonly permissionWarning = signal<boolean>(false);
  readonly transactionsChanged$ = this.transactionsChangedSubject.asObservable();
  readonly openPendingEvent$ = this.openPendingEventSubject.asObservable();
  readonly backPressed$ = this.backPressedSubject.asObservable();

  async initialize(): Promise<void> {
    if (!this.listenerInitialized) {
      if (!this.listenerInitPromise) {
        this.listenerInitPromise = (async () => {
          await this.bridge.addListener('transactionsChanged', () => {
            this.transactionsChangedSubject.next();
          });
          await this.bridge.addListener('openPendingEvent', (data) => {
            if (data?.eventId) {
              this.openPendingEventSubject.next(data.eventId);
            }
          });
          await this.bridge.addListener('backPressed', () => {
            this.backPressedSubject.next();
          });
          this.listenerInitialized = true;
        })().catch((err) => {
          this.listenerInitPromise = null;
          throw err;
        });
      }
      await this.listenerInitPromise;
    }
    await this.refreshStatus();
  }

  async refreshStatus(): Promise<void> {
    this.loading.set(true);
    try {
      const [access, integrations] = await Promise.all([
        this.bridge.getNotificationAccessStatus(),
        this.bridge.getIntegrationStatus(),
      ]);
      const previouslyGranted = this.accessStatus().granted;
      this.accessStatus.set(access);
      this.integrationStatus.set(integrations);
      this.permissionWarning.set(previouslyGranted && !access.granted);
    } finally {
      this.loading.set(false);
    }
  }

  async openNotificationSettings(): Promise<void> {
    await this.bridge.openNotificationSettings();
  }

  async requestPostNotificationsPermission(): Promise<boolean> {
    const res = await this.bridge.requestPostNotificationsPermission();
    await this.refreshStatus();
    return res.granted;
  }

  async getCaptureHealth(): Promise<CaptureHealthStatus> {
    return this.bridge.getCaptureHealth();
  }

  async openBatteryOptimizationSettings(): Promise<void> {
    await this.bridge.openBatteryOptimizationSettings();
  }

  async getSampleCaptureStatus(): Promise<SampleCaptureStatus> {
    return this.bridge.getSampleCaptureStatus();
  }

  async setSampleCaptureEnabled(enabled: boolean): Promise<SampleCaptureStatus> {
    return this.bridge.setSampleCaptureEnabled({ enabled });
  }

  async clearSampleCapture(): Promise<void> {
    await this.bridge.clearSampleCapture();
  }

  async recordPendingCalibrationSample(input: {
    packageName: string;
    bankHint?: string | null;
    redactedSummary: string;
    classifiedAs: 'INCOME' | 'EXPENSE' | 'TRANSFER' | 'REFUND' | 'REJECTED';
    postedAtUtcMillis?: number;
  }): Promise<{ ok: boolean; count: number }> {
    return this.bridge.recordPendingCalibrationSample(input);
  }

  async getAppSecuritySettings(): Promise<AppSecuritySettings> {
    return this.bridge.getAppSecuritySettings();
  }

  async setAppLockSettings(input: { enabled: boolean; graceSeconds: number }): Promise<AppSecuritySettings> {
    return this.bridge.setAppLockSettings(input);
  }

  async getLocalAiStatus(): Promise<LocalAiStatus> {
    return this.bridge.getLocalAiStatus();
  }

  async updateLocalAiSettings(input: UpdateLocalAiSettingsInput): Promise<LocalAiStatus> {
    return this.bridge.updateLocalAiSettings(input);
  }

  async downloadLocalAiModel(wifiOnly?: boolean): Promise<LocalAiStatus> {
    return this.bridge.downloadLocalAiModel(wifiOnly !== undefined ? { wifiOnly } : undefined);
  }

  async cancelLocalAiDownload(): Promise<LocalAiStatus> {
    return this.bridge.cancelLocalAiDownload();
  }

  async importLocalAiModel(): Promise<LocalAiStatus> {
    return this.bridge.importLocalAiModel();
  }

  async deleteLocalAiModel(): Promise<LocalAiStatus> {
    return this.bridge.deleteLocalAiModel();
  }

  async analyzePendingWithLocalAi(eventId: string): Promise<{ ok: boolean; queued: boolean }> {
    return this.bridge.analyzePendingWithLocalAi({ eventId });
  }

  async recordCreditCardPayment(input: {
    fromAccountId: string;
    toCardAccountId: string;
    amountMinor: number;
    transactionAt?: number;
    description?: string;
  }): Promise<{ ok: boolean; debitTransactionId: string; creditTransactionId: string }> {
    const res = await this.bridge.recordCreditCardPayment(input);
    if (res.ok) {
      this.transactionsChangedSubject.next();
    }
    return res;
  }

  async exportEncryptedBackup(passphrase: string): Promise<ExportBackupResult> {
    return this.bridge.exportEncryptedBackup({ passphrase });
  }

  async importEncryptedBackup(passphrase: string): Promise<ImportBackupResult> {
    const res = await this.bridge.importEncryptedBackup({ passphrase });
    if (res.ok) {
      this.transactionsChangedSubject.next();
    }
    return res;
  }

  async getPendingNotificationEvents(): Promise<PendingNotificationEvent[]> {
    return (await this.bridge.getPendingNotificationEvents()).events;
  }

  async getPendingNotificationEventById(id: string): Promise<PendingNotificationEvent | null> {
    return (await this.bridge.getPendingNotificationEventById({ id })).event;
  }

  async getOpenPendingCount(): Promise<number> {
    return (await this.bridge.getOpenPendingCount()).count;
  }

  async getCajaSocialSmsConfig(): Promise<CajaSocialSmsConfig> {
    return this.bridge.getCajaSocialSmsConfig();
  }

  async setCajaSocialSmsConfig(input: {
    enabled: boolean;
    smsPackage: string;
    senders: string[];
  }): Promise<CajaSocialSmsConfig> {
    return this.bridge.setCajaSocialSmsConfig(input);
  }

  async getGoogleWalletConfig(): Promise<GoogleWalletConfig> {
    return this.bridge.getGoogleWalletConfig();
  }

  async setGoogleWalletConfig(input: { enabled: boolean }): Promise<GoogleWalletConfig> {
    return this.bridge.setGoogleWalletConfig(input);
  }

  async resolvePendingNotificationEvent(
    input: ResolvePendingNotificationInput,
  ): Promise<ResolvePendingNotificationResult> {
    return this.bridge.resolvePendingNotificationEvent(input);
  }

  async dismissPendingNotificationEvent(id: string): Promise<void> {
    await this.bridge.dismissPendingNotificationEvent({ id });
  }

  async consumePendingLaunchEvent(): Promise<string | null> {
    const res = await this.bridge.consumePendingLaunchEvent();
    return res?.eventId ?? null;
  }

  async moveAppToBackground(): Promise<{ ok: boolean }> {
    return this.bridge.moveAppToBackground();
  }

  async toggleBank(bank: BankIntegrationStatus): Promise<void> {
    const current = this.integrationStatus().banks;
    const nextEnabled: BankCode[] = current
      .filter((item) => (item.code === bank.code ? !item.enabled : item.enabled))
      .map((item) => item.code);

    const updated = await this.bridge.setEnabledBanks({ banks: nextEnabled });
    this.integrationStatus.set(updated);
  }

  async getAccounts(includeArchived = false): Promise<Account[]> {
    const res = await this.bridge.getAccounts({ includeArchived });
    return res.accounts;
  }

  async createAccount(input: CreateAccount): Promise<Account> {
    return this.bridge.createAccount(input);
  }

  async updateAccount(input: UpdateAccount): Promise<Account> {
    return this.bridge.updateAccount(input);
  }

  async archiveAccount(id: string, archived: boolean): Promise<Account> {
    return this.bridge.archiveAccount({ id, archived });
  }

  async getCategories(type?: CategoryType): Promise<Category[]> {
    const res = await this.bridge.getCategories(type ? { type } : {});
    return res.categories;
  }

  async createCategory(input: CreateCategory): Promise<Category> {
    return this.bridge.createCategory(input);
  }

  async updateCategory(input: UpdateCategory): Promise<Category> {
    return this.bridge.updateCategory(input);
  }

  async deleteCategory(id: string): Promise<void> {
    await this.bridge.deleteCategory({ id });
  }

  async getTransactions(filters: TransactionFilters = {}): Promise<Transaction[]> {
    const res = await this.bridge.getTransactions(filters);
    return res.transactions;
  }

  async createTransaction(input: CreateTransaction): Promise<Transaction> {
    return this.bridge.createTransaction(input);
  }

  async updateTransaction(input: UpdateTransaction): Promise<Transaction> {
    return this.bridge.updateTransaction(input);
  }

  async voidTransaction(id: string): Promise<Transaction> {
    return this.bridge.voidTransaction({ id });
  }

  async getDashboard(filters: DashboardFilters = {}): Promise<DashboardSummary> {
    return this.bridge.getDashboard(filters);
  }

  async getAnnualIncomeTaxSummary(taxYear = 2026): Promise<AnnualIncomeTaxSummary> {
    return this.bridge.getAnnualIncomeTaxSummary({ taxYear });
  }

  async getClassificationRules(): Promise<ClassificationRule[]> {
    return (await this.bridge.getClassificationRules()).rules;
  }

  async createClassificationRule(input: CreateClassificationRule): Promise<ClassificationRule> {
    return this.bridge.createClassificationRule(input);
  }

  async updateClassificationRule(input: UpdateClassificationRule): Promise<ClassificationRule> {
    return this.bridge.updateClassificationRule(input);
  }

  async deleteClassificationRule(id: string): Promise<void> {
    await this.bridge.deleteClassificationRule({ id });
  }

  async getSuggestedTransfers(): Promise<SuggestedTransfer[]> {
    return (await this.bridge.getSuggestedTransfers()).transfers;
  }

  async confirmTransfer(id: string): Promise<void> {
    await this.bridge.confirmTransfer({ id });
  }

  async dismissTransfer(id: string): Promise<void> {
    await this.bridge.dismissTransfer({ id });
  }

  async previewStatementImport(input: StatementImportInput): Promise<StatementImportPreview> {
    return this.bridge.previewStatementImport(input);
  }

  async confirmStatementImport(input: StatementImportInput): Promise<ImportHistoryRecord> {
    return this.bridge.confirmStatementImport(input);
  }

  async getImportHistory(): Promise<ImportHistoryRecord[]> {
    return (await this.bridge.getImportHistory()).imports;
  }

  async previewReconciliation(accountId: string, realBalanceMinor: number): Promise<ReconciliationPreview> {
    return this.bridge.previewReconciliation({ accountId, realBalanceMinor });
  }

  async confirmReconciliation(input: {
    accountId: string;
    realBalanceMinor: number;
    applyAdjustment: boolean;
    notes?: string;
  }): Promise<ReconciliationRecord> {
    return this.bridge.confirmReconciliation(input);
  }

  async getReconciliations(accountId?: string): Promise<ReconciliationRecord[]> {
    return (await this.bridge.getReconciliations(accountId ? { accountId } : {})).reconciliations;
  }
}
