import { PluginListenerHandle, WebPlugin, registerPlugin } from '@capacitor/core';
import {
  Account,
  AnnualIncomeTaxSummary,
  AppSecuritySettings,
  BankAnnualIncomeBreakdown,
  BankCode,
  CajaSocialSmsConfig,
  CaptureHealthStatus,
  Category,
  CategoryExpenseBreakdown,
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
  MonthlyComparisonPoint,
  NotificationAccessStatus,
  ObfuscatedNotificationSample,
  PendingNotificationEvent,
  ReconciliationPreview,
  ReconciliationRecord,
  ResolvePendingNotificationInput,
  ResolvePendingNotificationResult,
  RuleMatchType,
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
import { bankLabel, bogotaDateParts, taxYearBoundsUtc } from '../../shared/utils/format.utils';

export interface FinanceBridgePlugin {
  getNotificationAccessStatus(): Promise<NotificationAccessStatus>;
  openNotificationSettings(): Promise<void>;
  requestPostNotificationsPermission(): Promise<{ granted: boolean }>;
  getCaptureHealth(): Promise<CaptureHealthStatus>;
  openBatteryOptimizationSettings(): Promise<void>;
  getSampleCaptureStatus(): Promise<SampleCaptureStatus>;
  setSampleCaptureEnabled(options: { enabled: boolean }): Promise<SampleCaptureStatus>;
  clearSampleCapture(): Promise<{ ok: boolean }>;
  recordPendingCalibrationSample(input: {
    packageName: string;
    bankHint?: string | null;
    redactedSummary: string;
    classifiedAs: 'INCOME' | 'EXPENSE' | 'TRANSFER' | 'REFUND' | 'REJECTED';
    postedAtUtcMillis?: number;
  }): Promise<{ ok: boolean; count: number }>;
  getAppSecuritySettings(): Promise<AppSecuritySettings>;
  setAppLockSettings(input: { enabled: boolean; graceSeconds: number }): Promise<AppSecuritySettings>;
  getLocalAiStatus(): Promise<LocalAiStatus>;
  updateLocalAiSettings(input: UpdateLocalAiSettingsInput): Promise<LocalAiStatus>;
  downloadLocalAiModel(options?: { wifiOnly?: boolean }): Promise<LocalAiStatus>;
  cancelLocalAiDownload(): Promise<LocalAiStatus>;
  importLocalAiModel(): Promise<LocalAiStatus>;
  deleteLocalAiModel(): Promise<LocalAiStatus>;
  analyzePendingWithLocalAi(options: { eventId: string }): Promise<{ ok: boolean; queued: boolean }>;
  recordCreditCardPayment(input: {
    fromAccountId: string;
    toCardAccountId: string;
    amountMinor: number;
    transactionAt?: number;
    description?: string;
  }): Promise<{ ok: boolean; debitTransactionId: string; creditTransactionId: string }>;
  exportEncryptedBackup(options: { passphrase: string }): Promise<ExportBackupResult>;
  importEncryptedBackup(options: { passphrase: string }): Promise<ImportBackupResult>;
  getIntegrationStatus(): Promise<IntegrationStatus>;
  setEnabledBanks(options: { banks: BankCode[] }): Promise<IntegrationStatus>;
  getPendingNotificationEvents(): Promise<{ events: PendingNotificationEvent[] }>;
  getPendingNotificationEventById(options: { id: string }): Promise<{ event: PendingNotificationEvent | null }>;
  getOpenPendingCount(): Promise<{ count: number }>;
  getCajaSocialSmsConfig(): Promise<CajaSocialSmsConfig>;
  setCajaSocialSmsConfig(input: {
    enabled: boolean;
    smsPackage: string;
    senders: string[];
  }): Promise<CajaSocialSmsConfig>;
  getGoogleWalletConfig(): Promise<GoogleWalletConfig>;
  setGoogleWalletConfig(input: { enabled: boolean }): Promise<GoogleWalletConfig>;
  resolvePendingNotificationEvent(
    input: ResolvePendingNotificationInput,
  ): Promise<ResolvePendingNotificationResult>;
  dismissPendingNotificationEvent(options: { id: string }): Promise<{ ok: boolean }>;
  consumePendingLaunchEvent(): Promise<{ eventId: string | null }>;
  moveAppToBackground(): Promise<{ ok: boolean }>;

  getAccounts(options?: { includeArchived?: boolean }): Promise<{ accounts: Account[] }>;
  createAccount(account: CreateAccount): Promise<Account>;
  updateAccount(account: UpdateAccount): Promise<Account>;
  archiveAccount(options: { id: string; archived: boolean }): Promise<Account>;

  getCategories(options?: { type?: CategoryType }): Promise<{ categories: Category[] }>;
  createCategory(category: CreateCategory): Promise<Category>;
  updateCategory(category: UpdateCategory): Promise<Category>;
  deleteCategory(options: { id: string }): Promise<{ ok: boolean }>;

  getTransactions(filters: TransactionFilters): Promise<{ transactions: Transaction[] }>;
  createTransaction(transaction: CreateTransaction): Promise<Transaction>;
  updateTransaction(transaction: UpdateTransaction): Promise<Transaction>;
  voidTransaction(options: { id: string }): Promise<Transaction>;

  getDashboard(filters: DashboardFilters): Promise<DashboardSummary>;
  getAnnualIncomeTaxSummary(options?: { taxYear?: number }): Promise<AnnualIncomeTaxSummary>;

  getClassificationRules(): Promise<{ rules: ClassificationRule[] }>;
  createClassificationRule(input: CreateClassificationRule): Promise<ClassificationRule>;
  updateClassificationRule(input: UpdateClassificationRule): Promise<ClassificationRule>;
  deleteClassificationRule(options: { id: string }): Promise<{ ok: boolean }>;

  getSuggestedTransfers(): Promise<{ transfers: SuggestedTransfer[] }>;
  confirmTransfer(options: { id: string }): Promise<{ ok: boolean }>;
  dismissTransfer(options: { id: string }): Promise<{ ok: boolean }>;

  previewStatementImport(input: StatementImportInput): Promise<StatementImportPreview>;
  confirmStatementImport(input: StatementImportInput): Promise<ImportHistoryRecord>;
  getImportHistory(): Promise<{ imports: ImportHistoryRecord[] }>;

  previewReconciliation(input: { accountId: string; realBalanceMinor: number }): Promise<ReconciliationPreview>;
  confirmReconciliation(input: {
    accountId: string;
    realBalanceMinor: number;
    applyAdjustment: boolean;
    notes?: string;
  }): Promise<ReconciliationRecord>;
  getReconciliations(options?: { accountId?: string }): Promise<{ reconciliations: ReconciliationRecord[] }>;

  addListener(
    eventName: 'transactionsChanged',
    listener: () => void,
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'openPendingEvent',
    listener: (data: { eventId: string }) => void,
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'backPressed',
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
  { id: 'exp-gmf-4x1000', name: 'Impuestos / 4x1000', type: 'EXPENSE', icon: 'receipt-outline', color: '#d97706', isSystem: true },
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
  private rules: ClassificationRule[] = [
    { id: 'rule-netflix', pattern: 'Netflix', matchType: 'CONTAINS', categoryId: 'exp-suscripciones', priority: 100, enabled: true },
    { id: 'rule-d1', pattern: 'D1', matchType: 'CONTAINS', categoryId: 'exp-alimentacion', priority: 90, enabled: true },
    { id: 'rule-uber', pattern: 'Uber', matchType: 'CONTAINS', categoryId: 'exp-transporte', priority: 90, enabled: true },
  ];
  private transfers: SuggestedTransfer[] = [];
  private importHistory: ImportHistoryRecord[] = [];
  private reconciliations: ReconciliationRecord[] = [];
  private pendingEvents: PendingNotificationEvent[] = [];
  private smsConfig: CajaSocialSmsConfig = {
    enabled: false,
    smsPackage: '',
    senders: [],
    availableApps: [
      { packageName: 'com.google.android.apps.messaging', installed: false },
      { packageName: 'com.samsung.android.messaging', installed: false },
    ],
    formatValidated: false,
  };
  private googleWalletConfig: GoogleWalletConfig = {
    enabled: false,
    packageName: 'com.google.android.apps.walletnfcrel',
    installed: false,
    formatValidated: false,
  };

  private sampleCaptureEnabled = false;
  private calibrationSamples: ObfuscatedNotificationSample[] = [];
  private appLockEnabled = false;
  private appLockGraceSeconds = 60;
  private lastBackupAtUtcMillis: number | null = null;
  private lastBackupSchemaVersion: number | null = null;
  private localAiStatus: LocalAiStatus = {
    aiEnabled: false,
    autoConfirmClearMovements: false,
    confidenceThreshold: 0.85,
    wifiOnlyDownload: true,
    modelState: 'NOT_INSTALLED',
    modelFileName: 'Qwen3-1.7B-Q4_K_M.gguf',
    modelFileSizeBytes: 0,
    approxSizeMb: 1060,
    downloadProgress: 0,
    hasSha256: false,
    lastError: null,
  };

  async getLocalAiStatus(): Promise<LocalAiStatus> {
    return { ...this.localAiStatus };
  }

  async updateLocalAiSettings(input: UpdateLocalAiSettingsInput): Promise<LocalAiStatus> {
    this.localAiStatus = {
      ...this.localAiStatus,
      ...(input.aiEnabled !== undefined ? { aiEnabled: input.aiEnabled } : {}),
      ...(input.autoConfirmClearMovements !== undefined
        ? { autoConfirmClearMovements: input.autoConfirmClearMovements }
        : {}),
      ...(input.confidenceThreshold !== undefined
        ? { confidenceThreshold: input.confidenceThreshold }
        : {}),
      ...(input.wifiOnlyDownload !== undefined
        ? { wifiOnlyDownload: input.wifiOnlyDownload }
        : {}),
    };
    return { ...this.localAiStatus };
  }

  async downloadLocalAiModel(): Promise<LocalAiStatus> {
    this.localAiStatus = {
      ...this.localAiStatus,
      modelState: 'READY',
      downloadProgress: 100,
      modelFileSizeBytes: 1060 * 1024 * 1024,
      hasSha256: true,
      lastError: null,
    };
    return { ...this.localAiStatus };
  }

  async cancelLocalAiDownload(): Promise<LocalAiStatus> {
    this.localAiStatus = {
      ...this.localAiStatus,
      modelState: 'NOT_INSTALLED',
      downloadProgress: 0,
    };
    return { ...this.localAiStatus };
  }

  async importLocalAiModel(): Promise<LocalAiStatus> {
    return { ...this.localAiStatus, cancelled: true };
  }

  async deleteLocalAiModel(): Promise<LocalAiStatus> {
    this.localAiStatus = {
      ...this.localAiStatus,
      aiEnabled: false,
      modelState: 'NOT_INSTALLED',
      modelFileSizeBytes: 0,
      downloadProgress: 0,
      hasSha256: false,
      lastError: null,
    };
    return { ...this.localAiStatus };
  }

  async analyzePendingWithLocalAi(_options: { eventId: string }): Promise<{ ok: boolean; queued: boolean }> {
    return { ok: true, queued: false };
  }

  async getNotificationAccessStatus(): Promise<NotificationAccessStatus> {
    return { granted: false, connected: false, postNotificationsGranted: false, isSimulated: true };
  }

  async openNotificationSettings(): Promise<void> {}

  async requestPostNotificationsPermission(): Promise<{ granted: boolean }> {
    return { granted: false };
  }

  async getCaptureHealth(): Promise<CaptureHealthStatus> {
    return {
      granted: false,
      connected: false,
      postNotificationsGranted: false,
      ignoringBatteryOptimizations: true,
      manufacturer: 'Web',
      lastNotificationAtUtcMillis: null,
      daysSinceLastNotification: null,
      status: 'DISCONNECTED',
      batteryGuideTitle: 'Android general',
      batteryGuideSteps:
        'Ajustes → Aplicaciones → Personal Finance → Batería → Sin restricciones para evitar que Android detenga la captura.',
      isSimulated: true,
    };
  }

  async openBatteryOptimizationSettings(): Promise<void> {}

  async getSampleCaptureStatus(): Promise<SampleCaptureStatus> {
    return { enabled: this.sampleCaptureEnabled, samples: [...this.calibrationSamples] };
  }

  async setSampleCaptureEnabled(options: { enabled: boolean }): Promise<SampleCaptureStatus> {
    this.sampleCaptureEnabled = options.enabled;
    if (!options.enabled) {
      this.calibrationSamples = [];
    }
    return { enabled: this.sampleCaptureEnabled, samples: [...this.calibrationSamples] };
  }

  async clearSampleCapture(): Promise<{ ok: boolean }> {
    this.calibrationSamples = [];
    return { ok: true };
  }

  async recordPendingCalibrationSample(input: {
    packageName: string;
    bankHint?: string | null;
    redactedSummary: string;
    classifiedAs: 'INCOME' | 'EXPENSE' | 'TRANSFER' | 'REFUND' | 'REJECTED';
    postedAtUtcMillis?: number;
  }): Promise<{ ok: boolean; count: number }> {
    const clean = input.redactedSummary
      .replace(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g, '<EMAIL>')
      .replace(/(?:\$|COP\s*)\s*\d[\d.,]*/gi, '$<MONTO>')
      .replace(/\b\d{4,}\b/g, '<NUM>')
      .trim();
    if (!clean) return { ok: false, count: this.calibrationSamples.length };
    this.calibrationSamples.unshift({
      id: makeId(),
      packageName: input.packageName,
      sourceType: 'PENDING_REVIEW',
      bankHint: input.bankHint ?? null,
      titleTemplate: '',
      textTemplate: clean,
      subTextTemplate: '',
      textLinesTemplates: [],
      isGroupSummary: false,
      capturedAtUtcMillis: input.postedAtUtcMillis ?? Date.now(),
      classifiedAs: input.classifiedAs,
    });
    if (this.calibrationSamples.length > 20) {
      this.calibrationSamples = this.calibrationSamples.slice(0, 20);
    }
    return { ok: true, count: this.calibrationSamples.length };
  }

  async getAppSecuritySettings(): Promise<AppSecuritySettings> {
    const currentSchemaVersion = 5;
    const daysSinceBackup =
      this.lastBackupAtUtcMillis !== null
        ? Math.floor(Math.max(0, Date.now() - this.lastBackupAtUtcMillis) / 86_400_000)
        : null;
    const schemaUpgradedSinceBackup =
      this.lastBackupSchemaVersion !== null && this.lastBackupSchemaVersion < currentSchemaVersion;
    return {
      appLockEnabled: this.appLockEnabled,
      graceSeconds: this.appLockGraceSeconds,
      biometricAvailable: false,
      lastBackupAtUtcMillis: this.lastBackupAtUtcMillis,
      lastBackupSchemaVersion: this.lastBackupSchemaVersion,
      currentSchemaVersion,
      daysSinceBackup,
      schemaUpgradedSinceBackup,
      backupReminderDue:
        this.lastBackupAtUtcMillis === null ||
        (daysSinceBackup !== null && daysSinceBackup >= 30) ||
        schemaUpgradedSinceBackup,
    };
  }

  async setAppLockSettings(input: { enabled: boolean; graceSeconds: number }): Promise<AppSecuritySettings> {
    this.appLockEnabled = Boolean(input.enabled);
    this.appLockGraceSeconds = Math.max(0, Math.min(600, Math.trunc(input.graceSeconds)));
    return this.getAppSecuritySettings();
  }

  async recordCreditCardPayment(input: {
    fromAccountId: string;
    toCardAccountId: string;
    amountMinor: number;
    transactionAt?: number;
    description?: string;
  }): Promise<{ ok: boolean; debitTransactionId: string; creditTransactionId: string }> {
    if (input.fromAccountId === input.toCardAccountId) {
      throw new Error('La cuenta origen y la tarjeta deben ser distintas.');
    }
    if (input.amountMinor <= 0) {
      throw new Error('El monto debe ser mayor a cero.');
    }
    const at = input.transactionAt ?? Date.now();
    const desc = input.description?.trim() || 'Pago de tarjeta de crédito';
    const debit = await this.createTransaction({
      accountId: input.fromAccountId,
      direction: 'DEBIT',
      type: 'TRANSFER',
      amountMinor: input.amountMinor,
      description: desc,
      transactionAt: at,
      status: 'CONFIRMED',
      sourceType: 'MANUAL_TRANSFER',
    });
    const credit = await this.createTransaction({
      accountId: input.toCardAccountId,
      direction: 'CREDIT',
      type: 'TRANSFER',
      amountMinor: input.amountMinor,
      description: desc,
      transactionAt: at,
      status: 'CONFIRMED',
      sourceType: 'MANUAL_TRANSFER',
    });
    return { ok: true, debitTransactionId: debit.id, creditTransactionId: credit.id };
  }

  async exportEncryptedBackup(): Promise<ExportBackupResult> {
    throw new Error('El respaldo cifrado con selector seguro de archivos está disponible en la app Android.');
  }

  async importEncryptedBackup(): Promise<ImportBackupResult> {
    throw new Error('La restauración cifrada con selector seguro de archivos está disponible en la app Android.');
  }

  async getPendingNotificationEvents(): Promise<{ events: PendingNotificationEvent[] }> {
    return { events: this.pendingEvents.filter((e) => e.status === 'PENDING').map((e) => ({ ...e })) };
  }

  async getPendingNotificationEventById(options: { id: string }): Promise<{ event: PendingNotificationEvent | null }> {
    const found = this.pendingEvents.find((e) => e.id === options.id);
    return { event: found ? { ...found } : null };
  }

  async getOpenPendingCount(): Promise<{ count: number }> {
    const openEvents = this.pendingEvents.filter((e) => e.status === 'PENDING');
    const sourceIds = new Set(openEvents.map((e) => e.sourceIdentifier));
    const openTxs = this.transactions.filter(
      (t) =>
        t.status === 'PENDING' &&
        !(t.sources ?? []).some((s) => sourceIds.has(s.sourceIdentifier)),
    );
    return { count: openEvents.length + openTxs.length };
  }

  async getCajaSocialSmsConfig(): Promise<CajaSocialSmsConfig> {
    return {
      ...this.smsConfig,
      senders: [...this.smsConfig.senders],
      availableApps: this.smsConfig.availableApps.map((a) => ({ ...a })),
    };
  }

  async setCajaSocialSmsConfig(input: {
    enabled: boolean;
    smsPackage: string;
    senders: string[];
  }): Promise<CajaSocialSmsConfig> {
    this.smsConfig = {
      ...this.smsConfig,
      enabled: input.enabled,
      smsPackage: input.smsPackage.trim(),
      senders: input.senders.map((s) => s.trim()).filter((s) => s.length > 0),
    };
    return this.getCajaSocialSmsConfig();
  }

  async getGoogleWalletConfig(): Promise<GoogleWalletConfig> {
    return { ...this.googleWalletConfig };
  }

  async setGoogleWalletConfig(input: { enabled: boolean }): Promise<GoogleWalletConfig> {
    this.googleWalletConfig = {
      ...this.googleWalletConfig,
      enabled: Boolean(input.enabled),
    };
    return this.getGoogleWalletConfig();
  }

  async resolvePendingNotificationEvent(
    input: ResolvePendingNotificationInput,
  ): Promise<ResolvePendingNotificationResult> {
    const idx = this.pendingEvents.findIndex((e) => e.id === input.id && e.status === 'PENDING');
    if (idx === -1) throw new Error('Pending event not found');
    const current = this.pendingEvents[idx];
    const finalAmount = input.amountMinor ?? current.detectedAmountMinor;
    const finalDirection = input.direction ?? current.detectedDirection;
    const finalType = input.type ?? current.detectedType ?? (finalDirection === 'CREDIT' ? 'INCOME' : finalDirection === 'DEBIT' ? 'EXPENSE' : null);
    const finalAccountId = input.accountId ?? current.suggestedAccountId;
    const missing: ('AMOUNT' | 'DIRECTION' | 'ACCOUNT')[] = [];
    if (!finalAmount || finalAmount <= 0) missing.push('AMOUNT');
    if (!finalDirection || !finalType) missing.push('DIRECTION');
    if (!finalAccountId) missing.push('ACCOUNT');

    if (missing.length > 0) {
      const updated: PendingNotificationEvent = {
        ...current,
        detectedAmountMinor: finalAmount,
        detectedDirection: finalDirection,
        detectedType: finalType,
        suggestedAccountId: finalAccountId,
        missingFields: missing,
      };
      this.pendingEvents[idx] = updated;
      return { status: 'STILL_MISSING_FIELDS', event: updated, missingFields: missing };
    }

    const tx = await this.createTransaction({
      accountId: finalAccountId!,
      direction: finalDirection!,
      type: finalType!,
      amountMinor: finalAmount!,
      categoryId: input.categoryId ?? current.suggestedCategoryId ?? undefined,
      description: input.description?.trim() || current.redactedSummary,
      reference: current.reference ?? undefined,
      transactionAt: current.postedAtUtcMillis,
      status: 'CONFIRMED',
      sourceType: 'NOTIFICATION_ASSISTED',
      sourceIdentifier: current.sourceIdentifier,
    });
    const resolved: PendingNotificationEvent = {
      ...current,
      detectedAmountMinor: finalAmount,
      detectedDirection: finalDirection,
      detectedType: finalType,
      suggestedAccountId: finalAccountId,
      status: 'RESOLVED',
      resolvedTransactionId: tx.id,
      missingFields: [],
    };
    this.pendingEvents[idx] = resolved;
    return { status: 'RESOLVED', transactionId: tx.id, event: resolved };
  }

  async dismissPendingNotificationEvent(options: { id: string }): Promise<{ ok: boolean }> {
    const idx = this.pendingEvents.findIndex((e) => e.id === options.id);
    if (idx !== -1) {
      this.pendingEvents[idx] = { ...this.pendingEvents[idx], status: 'DISMISSED' };
      this.notifyListeners('transactionsChanged', {});
    }
    return { ok: true };
  }

  async consumePendingLaunchEvent(): Promise<{ eventId: string | null }> {
    return { eventId: null };
  }

  async moveAppToBackground(): Promise<{ ok: boolean }> {
    return { ok: true };
  }

  async getIntegrationStatus(): Promise<IntegrationStatus> {
    return {
      isSimulated: true,
      banks: [
        {
          code: 'NEQUI',
          name: 'Nequi',
          enabled: this.enabledBanks.has('NEQUI'),
          packageVerified: false,
          packageInstalled: false,
          rulesValidated: false,
          validationStatus: 'PENDING_SAMPLES',
          processedCount: 0,
          pendingCount: 0,
          lastOutcome: null,
          lastReason: null,
          lastEventAtUtcMillis: null,
        },
        {
          code: 'NU',
          name: 'Nu',
          enabled: this.enabledBanks.has('NU'),
          packageVerified: false,
          packageInstalled: false,
          rulesValidated: false,
          validationStatus: 'PENDING_SAMPLES',
          processedCount: 0,
          pendingCount: 0,
          lastOutcome: null,
          lastReason: null,
          lastEventAtUtcMillis: null,
        },
        {
          code: 'CAJA_SOCIAL',
          name: 'Banco Caja Social',
          enabled: this.enabledBanks.has('CAJA_SOCIAL'),
          packageVerified: false,
          packageInstalled: false,
          rulesValidated: false,
          validationStatus: 'PENDING_SAMPLES',
          processedCount: 0,
          pendingCount: 0,
          lastOutcome: null,
          lastReason: null,
          lastEventAtUtcMillis: null,
        },
      ],
    };
  }

  async setEnabledBanks(options: { banks: BankCode[] }): Promise<IntegrationStatus> {
    this.enabledBanks = new Set(options.banks);
    return this.getIntegrationStatus();
  }

  async getAccounts(options?: { includeArchived?: boolean }): Promise<{ accounts: Account[] }> {
    const includeArchived = options?.includeArchived ?? false;
    const now = Date.now();
    const list = this.accounts
      .filter((a) => includeArchived || !a.archived)
      .map((a) => this.enrichAccountWithBalanceAndCycle(a, now))
      .sort((a, b) => a.name.localeCompare(b.name));
    return { accounts: list };
  }

  async createAccount(input: CreateAccount): Promise<Account> {
    const isCc = input.type === 'CREDIT_CARD';
    const supportsGmf = input.type === 'SAVINGS' || input.type === 'DEPOSIT';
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
      billingClosingDay: isCc ? (input.billingClosingDay ?? null) : null,
      paymentDueDay: isCc ? (input.paymentDueDay ?? null) : null,
      gmfEnabled: supportsGmf ? Boolean(input.gmfEnabled) : false,
      statementBalanceMinor: null,
      statementCycleStartUtcMillis: null,
      statementCycleEndUtcMillis: null,
    };
    this.accounts.push(acc);
    this.notifyListeners('transactionsChanged', {});
    return this.enrichAccountWithBalanceAndCycle(acc, Date.now());
  }

  async updateAccount(input: UpdateAccount): Promise<Account> {
    const idx = this.accounts.findIndex((a) => a.id === input.id);
    if (idx === -1) throw new Error('Account not found');
    const current = this.accounts[idx];
    const nextType = input.type ?? current.type;
    const isCc = nextType === 'CREDIT_CARD';
    const supportsGmf = nextType === 'SAVINGS' || nextType === 'DEPOSIT';
    const updated: Account = {
      ...current,
      bankCode: input.bankCode ?? current.bankCode,
      name: input.name?.trim() ?? current.name,
      type: nextType,
      initialBalanceMinor:
        input.initialBalanceMinor !== undefined ? Math.trunc(input.initialBalanceMinor) : current.initialBalanceMinor,
      cutoffDate: input.cutoffDate ?? current.cutoffDate,
      archived: input.archived ?? current.archived,
      billingClosingDay: isCc
        ? (input.billingClosingDay !== undefined ? input.billingClosingDay : (current.billingClosingDay ?? null))
        : null,
      paymentDueDay: isCc
        ? (input.paymentDueDay !== undefined ? input.paymentDueDay : (current.paymentDueDay ?? null))
        : null,
      gmfEnabled: supportsGmf
        ? (input.gmfEnabled !== undefined ? Boolean(input.gmfEnabled) : Boolean(current.gmfEnabled))
        : false,
    };
    this.accounts[idx] = updated;
    this.notifyListeners('transactionsChanged', {});
    return this.enrichAccountWithBalanceAndCycle(updated, Date.now());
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

  async deleteCategory(options: { id: string }): Promise<{ ok: boolean }> {
    const idx = this.categories.findIndex((c) => c.id === options.id);
    if (idx === -1) throw new Error('Category not found');
    if (this.categories[idx].isSystem) {
      throw new Error('No puedes eliminar una categoría base del sistema.');
    }
    if (this.transactions.some((t) => t.categoryId === options.id)) {
      throw new Error('No puedes eliminar esta categoría porque tiene movimientos asociados.');
    }
    this.categories.splice(idx, 1);
    this.rules = this.rules.filter((r) => r.categoryId !== options.id);
    this.notifyListeners('transactionsChanged', {});
    return { ok: true };
  }

  async getTransactions(filters: TransactionFilters): Promise<{ transactions: Transaction[] }> {
    const accMap = new Map(this.accounts.map((a) => [a.id, a]));
    const catMap = new Map(this.categories.map((c) => [c.id, c]));
    const search = filters.search?.trim().toLowerCase();

    const filtered = this.transactions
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
        if (search) {
          const matchesDesc = tx.description.toLowerCase().includes(search);
          const matchesRef = Boolean(tx.reference && tx.reference.toLowerCase().includes(search));
          if (!matchesDesc && !matchesRef) return false;
        }
        return true;
      })
      .sort((a, b) => b.transactionAt - a.transactionAt);

    const offset = Math.max(0, filters.offset ?? 0);
    const sliced =
      filters.limit !== undefined && filters.limit > 0
        ? filtered.slice(offset, offset + filters.limit)
        : offset > 0
          ? filtered.slice(offset)
          : filtered;

    const list = sliced.map((tx) => {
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
    const anchorParts = bogotaDateParts(filters.toUtcMillis ?? Date.now());
    for (let i = 5; i >= 0; i--) {
      const d = new Date(Date.UTC(anchorParts.year, anchorParts.month - i, 15, 17, 0, 0));
      const p = bogotaDateParts(d.getTime());
      const monthKey = `${p.year}-${String(p.month + 1).padStart(2, '0')}`;
      const label = d.toLocaleString('es-CO', { month: 'short', timeZone: 'America/Bogota' });
      const mTxs = this.transactions.filter((t) => {
        if (t.status !== 'CONFIRMED') return false;
        const tp = bogotaDateParts(t.transactionAt);
        return `${tp.year}-${String(tp.month + 1).padStart(2, '0')}` === monthKey;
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

  async getAnnualIncomeTaxSummary(options?: { taxYear?: number }): Promise<AnnualIncomeTaxSummary> {
    const taxYear = options?.taxYear ?? 2026;
    const OFFICIAL_UVT_MINOR: Record<number, number> = {
      2025: 4_979_900,
      2026: 5_237_400,
      2027: 5_567_300,
    };
    const OFFICIAL_SOURCE: Record<number, string> = {
      2025: 'Arts. 592, 593 y 594-3 E.T. · Resolución DIAN 000193 de 2024 (UVT 2025: $49.799)',
      2026: 'Arts. 592, 593 y 594-3 E.T. · Resolución DIAN 000238 del 15-12-2025 (UVT 2026: $52.374)',
      2027: 'Art. 594-3 E.T. · Resolución DIAN 000045 del 23-12-2026 (UVT 2027: $55.673)',
    };
    const { fromUtcMillis, toUtcMillis } = taxYearBoundsUtc(taxYear);
    const accMap = new Map(this.accounts.map((a) => [a.id, a]));

    const inYear = this.transactions.filter(
      (tx) =>
        tx.transactionAt >= fromUtcMillis &&
        tx.transactionAt <= toUtcMillis &&
        tx.currency === 'COP' &&
        accMap.has(tx.accountId),
    );

    const isBankAccount = (accountId: string) => {
      const acc = accMap.get(accountId);
      return acc !== undefined && acc.type !== 'CASH' && acc.bankCode !== 'CASH';
    };

    const eligible = inYear.filter(
      (tx) =>
        tx.status === 'CONFIRMED' &&
        tx.type === 'INCOME' &&
        tx.direction === 'CREDIT' &&
        isBankAccount(tx.accountId),
    );
    const excludedTransfersMinor = inYear
      .filter(
        (tx) =>
          tx.status === 'CONFIRMED' &&
          tx.type === 'TRANSFER' &&
          tx.direction === 'CREDIT' &&
          isBankAccount(tx.accountId),
      )
      .reduce((s, tx) => s + tx.amountMinor, 0);
    const excludedRefundsAndAdjustmentsMinor = inYear
      .filter(
        (tx) =>
          tx.status === 'CONFIRMED' &&
          (tx.type === 'REFUND' || tx.type === 'ADJUSTMENT') &&
          tx.direction === 'CREDIT' &&
          isBankAccount(tx.accountId),
      )
      .reduce((s, tx) => s + tx.amountMinor, 0);

    const bankCredits = inYear.filter(
      (tx) => tx.status === 'CONFIRMED' && tx.direction === 'CREDIT' && isBankAccount(tx.accountId),
    );
    const bankSelfTransfersCreditMinor = excludedTransfersMinor;
    const estimatedBankConsignmentsMinor = bankCredits.reduce((s, tx) => s + tx.amountMinor, 0);

    const pendingIncomeCount = inYear.filter(
      (tx) =>
        tx.status === 'PENDING' &&
        tx.type === 'INCOME' &&
        tx.direction === 'CREDIT' &&
        isBankAccount(tx.accountId),
    ).length;

    const totalIncomeMinor = eligible.reduce((s, tx) => s + tx.amountMinor, 0);
    const bankBuckets = new Map<string, { amountMinor: number; count: number }>();
    for (const tx of bankCredits) {
      const code = accMap.get(tx.accountId)?.bankCode ?? 'OTHER';
      const prev = bankBuckets.get(code) ?? { amountMinor: 0, count: 0 };
      bankBuckets.set(code, { amountMinor: prev.amountMinor + tx.amountMinor, count: prev.count + 1 });
    }
    const byBankBreakdown: BankAnnualIncomeBreakdown[] = [...bankBuckets.entries()]
      .map(([bankCode, info]) => ({
        bankCode,
        bankName: bankLabel(bankCode),
        amountMinor: info.amountMinor,
        transactionCount: info.count,
      }))
      .sort((a, b) => b.amountMinor - a.amountMinor);

    const uvtValueMinor = OFFICIAL_UVT_MINOR[taxYear] ?? null;
    const thresholdUvt = 1400;
    const thresholdMinor = uvtValueMinor !== null ? uvtValueMinor * thresholdUvt : null;
    const remainingMinor = thresholdMinor !== null ? Math.max(0, thresholdMinor - totalIncomeMinor) : null;
    const progressPercent =
      thresholdMinor !== null && thresholdMinor > 0 ? (totalIncomeMinor * 100) / thresholdMinor : null;
    const exceededReference = thresholdMinor !== null && totalIncomeMinor >= thresholdMinor;

    const bankConsignmentsRemainingMinor =
      thresholdMinor !== null ? Math.max(0, thresholdMinor - estimatedBankConsignmentsMinor) : null;
    const bankConsignmentsProgressPercent =
      thresholdMinor !== null && thresholdMinor > 0
        ? (estimatedBankConsignmentsMinor * 100) / thresholdMinor
        : null;
    const bankConsignmentsExceeded =
      thresholdMinor !== null && estimatedBankConsignmentsMinor >= thresholdMinor;

    const isCreditCardAccount = (accountId: string) => {
      const acc = accMap.get(accountId);
      return acc !== undefined && acc.type === 'CREDIT_CARD';
    };
    const ccPurchases = inYear.filter(
      (tx) =>
        tx.status === 'CONFIRMED' &&
        tx.type === 'EXPENSE' &&
        tx.direction === 'DEBIT' &&
        isCreditCardAccount(tx.accountId),
    );
    const grossCcPurchasesMinor = ccPurchases.reduce((s, tx) => s + tx.amountMinor, 0);
    const creditCardTransactionCount = ccPurchases.length;
    const creditCardRefundsMinor = inYear
      .filter(
        (tx) =>
          tx.status === 'CONFIRMED' &&
          tx.type === 'REFUND' &&
          tx.direction === 'CREDIT' &&
          isCreditCardAccount(tx.accountId),
      )
      .reduce((s, tx) => s + tx.amountMinor, 0);
    const creditCardConsumptionMinor = Math.max(0, grossCcPurchasesMinor - creditCardRefundsMinor);
    const creditCardRemainingMinor =
      thresholdMinor !== null ? Math.max(0, thresholdMinor - creditCardConsumptionMinor) : null;
    const creditCardProgressPercent =
      thresholdMinor !== null && thresholdMinor > 0
        ? (creditCardConsumptionMinor * 100) / thresholdMinor
        : null;
    const creditCardExceeded =
      thresholdMinor !== null && creditCardConsumptionMinor >= thresholdMinor;

    return {
      taxYear,
      declarationYear: taxYear + 1,
      uvtVerified: uvtValueMinor !== null,
      uvtValueMinor,
      thresholdUvt,
      thresholdMinor,
      totalIncomeMinor,
      remainingMinor,
      progressPercent,
      exceededReference,
      confirmedIncomeCount: eligible.length,
      pendingIncomeCount,
      excludedTransfersMinor,
      excludedRefundsAndAdjustmentsMinor,
      bankSelfTransfersCreditMinor,
      estimatedBankConsignmentsMinor,
      bankConsignmentsRemainingMinor,
      bankConsignmentsProgressPercent,
      bankConsignmentsExceeded,
      creditCardConsumptionMinor,
      creditCardRefundsMinor,
      creditCardTransactionCount,
      creditCardRemainingMinor,
      creditCardProgressPercent,
      creditCardExceeded,
      normativeSource:
        OFFICIAL_SOURCE[taxYear] ??
        'Arts. 592, 593 y 594-3 E.T. (UVT oficial pendiente de resolución definitiva DIAN)',
      byBankBreakdown,
    };
  }

  async getClassificationRules(): Promise<{ rules: ClassificationRule[] }> {
    return { rules: [...this.rules].sort((a, b) => b.priority - a.priority) };
  }

  async createClassificationRule(input: CreateClassificationRule): Promise<ClassificationRule> {
    const cleanPattern = input.pattern.trim();
    if (!cleanPattern) throw new Error('Ingresa un texto o patrón para la regla.');
    const matchType: RuleMatchType = input.matchType ?? 'CONTAINS';
    const priority = input.priority ?? 95;
    if (priority < 1 || priority > 1000) throw new Error('La prioridad debe estar entre 1 y 1000.');
    if (!this.categories.some((c) => c.id === input.categoryId)) {
      throw new Error('Categoría no encontrada.');
    }
    this.validateRulePatternAndConflicts(cleanPattern, matchType);

    const rule: ClassificationRule = {
      id: makeId(),
      pattern: cleanPattern,
      matchType,
      categoryId: input.categoryId,
      priority,
      enabled: true,
    };
    this.rules.push(rule);
    this.notifyListeners('transactionsChanged', {});
    return { ...rule };
  }

  async updateClassificationRule(input: UpdateClassificationRule): Promise<ClassificationRule> {
    const idx = this.rules.findIndex((r) => r.id === input.id);
    if (idx === -1) throw new Error('Regla no encontrada.');
    const current = this.rules[idx];
    const nextPattern = input.pattern !== undefined ? input.pattern.trim() : current.pattern;
    if (!nextPattern) throw new Error('Ingresa un texto o patrón para la regla.');
    const nextMatchType = input.matchType ?? current.matchType;
    const nextCategoryId = input.categoryId ?? current.categoryId;
    if (!this.categories.some((c) => c.id === nextCategoryId)) {
      throw new Error('Categoría no encontrada.');
    }
    const nextPriority = input.priority ?? current.priority;
    if (nextPriority < 1 || nextPriority > 1000) throw new Error('La prioridad debe estar entre 1 y 1000.');
    const nextEnabled = input.enabled ?? current.enabled;
    this.validateRulePatternAndConflicts(nextPattern, nextMatchType, current.id);

    const updated: ClassificationRule = {
      ...current,
      pattern: nextPattern,
      matchType: nextMatchType,
      categoryId: nextCategoryId,
      priority: nextPriority,
      enabled: nextEnabled,
    };
    this.rules[idx] = updated;
    this.notifyListeners('transactionsChanged', {});
    return { ...updated };
  }

  async deleteClassificationRule(options: { id: string }): Promise<{ ok: boolean }> {
    const idx = this.rules.findIndex((r) => r.id === options.id);
    if (idx === -1) throw new Error('Regla no encontrada.');
    this.rules.splice(idx, 1);
    this.notifyListeners('transactionsChanged', {});
    return { ok: true };
  }

  private validateRulePatternAndConflicts(
    cleanPattern: string,
    matchType: RuleMatchType,
    excludeId?: string,
  ): void {
    if (matchType === 'REGEX') {
      try {
        new RegExp(cleanPattern, 'i');
      } catch {
        throw new Error('La expresión regular no es válida.');
      }
    }
    const normKey = (p: string, mt: RuleMatchType) =>
      mt === 'REGEX'
        ? p.trim()
        : p
            .trim()
            .normalize('NFD')
            .replace(/[\u0300-\u036f]/g, '')
            .toLowerCase();
    const target = normKey(cleanPattern, matchType);
    const conflict = this.rules.some(
      (r) => r.id !== excludeId && r.matchType === matchType && normKey(r.pattern, matchType) === target,
    );
    if (conflict) {
      throw new Error('Ya existe una regla con ese mismo patrón y tipo de coincidencia.');
    }
  }

  async getSuggestedTransfers(): Promise<{ transfers: SuggestedTransfer[] }> {
    return { transfers: [...this.transfers] };
  }

  async confirmTransfer(options: { id: string }): Promise<{ ok: boolean }> {
    const t = this.transfers.find((x) => x.id === options.id);
    if (t) t.status = 'CONFIRMED';
    this.notifyListeners('transactionsChanged', {});
    return { ok: true };
  }

  async dismissTransfer(options: { id: string }): Promise<{ ok: boolean }> {
    const t = this.transfers.find((x) => x.id === options.id);
    if (t) t.status = 'REJECTED';
    this.notifyListeners('transactionsChanged', {});
    return { ok: true };
  }

  async previewStatementImport(input: StatementImportInput): Promise<StatementImportPreview> {
    if (input.format !== 'CSV') {
      return {
        fileName: input.fileName,
        format: input.format,
        fileHashSha256: 'web-preview',
        alreadyImported: false,
        supported: false,
        errorMessage: `El formato ${input.format} requiere un extracto real anonimizado para validar su estructura. Usa la plantilla CSV mientras tanto.`,
        totalFound: 0,
        newCount: 0,
        duplicateCount: 0,
        pendingCount: 0,
        newIncomeMinor: 0,
        newExpenseMinor: 0,
      };
    }
    const text = atob(input.contentBase64).replace(/^\uFEFF/, '');
    const lines = text.split(/\r?\n/).filter((l) => l.trim().length > 0);
    const dataRows = lines.slice(1);
    return {
      fileName: input.fileName,
      format: input.format,
      fileHashSha256: `web-${input.contentBase64.length}`,
      alreadyImported: this.importHistory.some((h) => h.fileName === input.fileName),
      supported: lines.length > 0,
      errorMessage: null,
      totalFound: dataRows.length,
      newCount: dataRows.length,
      duplicateCount: 0,
      pendingCount: 0,
      newIncomeMinor: 0,
      newExpenseMinor: 0,
    };
  }

  async confirmStatementImport(input: StatementImportInput): Promise<ImportHistoryRecord> {
    const preview = await this.previewStatementImport(input);
    if (!preview.supported) throw new Error(preview.errorMessage ?? 'Formato no soportado');
    const record: ImportHistoryRecord = {
      id: makeId(),
      accountId: input.accountId,
      fileName: input.fileName,
      fileFormat: input.format,
      fileHashSha256: preview.fileHashSha256,
      status: 'COMPLETED',
      importedCount: preview.newCount,
      createdAt: Date.now(),
    };
    this.importHistory.unshift(record);
    this.notifyListeners('transactionsChanged', {});
    return record;
  }

  async getImportHistory(): Promise<{ imports: ImportHistoryRecord[] }> {
    return { imports: [...this.importHistory] };
  }

  async previewReconciliation(input: { accountId: string; realBalanceMinor: number }): Promise<ReconciliationPreview> {
    const acc = this.accounts.find((a) => a.id === input.accountId);
    if (!acc) throw new Error('Account not found');
    const calculated = this.computeBalance(acc);
    const diff = input.realBalanceMinor - calculated;
    const pendingTxs = this.transactions.filter(
      (t) => t.accountId === acc.id && t.status === 'PENDING' && t.transactionAt >= acc.cutoffDate,
    );
    const pendingCount = this.transactions.filter((t) => t.accountId === acc.id && t.status === 'PENDING').length;
    const pendingAmountMinor = pendingTxs.reduce((sum, tx) => {
      if (acc.type === 'CREDIT_CARD') {
        return sum + (tx.direction === 'DEBIT' ? tx.amountMinor : -tx.amountMinor);
      }
      return sum + (tx.direction === 'CREDIT' ? tx.amountMinor : -tx.amountMinor);
    }, 0);
    const openPendingEventsCount = this.pendingEvents.filter(
      (ev) =>
        ev.status === 'PENDING' &&
        (ev.suggestedAccountId === acc.id || (!ev.suggestedAccountId && ev.bankCode === acc.bankCode)),
    ).length;

    const confirmedAfterCutoff = this.transactions
      .filter((t) => t.accountId === acc.id && t.status === 'CONFIRMED' && t.transactionAt >= acc.cutoffDate)
      .sort((a, b) => a.transactionAt - b.transactionAt);
    let possibleDuplicateCount = 0;
    const dayMs = 24 * 60 * 60 * 1000;
    for (let i = 0; i < confirmedAfterCutoff.length; i++) {
      const a = confirmedAfterCutoff[i];
      const hasDup = confirmedAfterCutoff
        .slice(i + 1)
        .some(
          (b) =>
            b.transactionAt - a.transactionAt <= dayMs &&
            b.amountMinor === a.amountMinor &&
            b.direction === a.direction,
        );
      if (hasDup) possibleDuplicateCount++;
    }

    const direction = diff === 0 ? null : acc.type === 'CREDIT_CARD' ? (diff > 0 ? 'DEBIT' : 'CREDIT') : diff > 0 ? 'CREDIT' : 'DEBIT';
    const notes: string[] = [];
    if (diff === 0) {
      notes.push('El saldo registrado coincide exactamente con el saldo real consultado.');
    } else {
      if (acc.type === 'CREDIT_CARD') {
        notes.push(
          diff > 0
            ? 'La deuda real es mayor que la registrada: pueden faltar compras, cuotas, intereses o comisiones.'
            : 'La deuda real es menor que la registrada: revisa pagos, abonos o devoluciones sin registrar, o posibles compras duplicadas.',
        );
      } else {
        notes.push(
          diff > 0
            ? 'El saldo real es mayor que el registrado: pueden faltar ingresos/rendimientos o existir gastos duplicados.'
            : 'El saldo real es menor que el registrado: pueden faltar gastos, retiros, comisiones o el 4x1000.',
        );
      }
      if (pendingCount > 0 && pendingAmountMinor === diff) {
        notes.push('Los movimientos pendientes de esta cuenta explican exactamente la diferencia.');
      } else if (pendingCount > 0) {
        notes.push(`Revisa primero los ${pendingCount} movimiento(s) en estado Pendiente antes de crear un ajuste.`);
      }
      if (openPendingEventsCount > 0) {
        notes.push(`Tienes ${openPendingEventsCount} aviso(s) por confirmar en la bandeja de Pendientes.`);
      }
      if (possibleDuplicateCount > 0) {
        notes.push(
          `Se detectaron ${possibleDuplicateCount} movimiento(s) con mismo monto y sentido en menos de 24 horas (posible duplicado).`,
        );
      }
    }

    return {
      accountId: acc.id,
      accountName: acc.name,
      realBalanceMinor: input.realBalanceMinor,
      calculatedBalanceMinor: calculated,
      differenceMinor: diff,
      pendingTransactionsCount: pendingCount,
      suggestedAdjustmentDirection: direction,
      suggestedAdjustmentAmountMinor: Math.abs(diff),
      pendingAmountMinor,
      openPendingEventsCount,
      possibleDuplicateCount,
      explanation: notes.join(' '),
    };
  }

  async confirmReconciliation(input: {
    accountId: string;
    realBalanceMinor: number;
    applyAdjustment: boolean;
    notes?: string;
  }): Promise<ReconciliationRecord> {
    const p = await this.previewReconciliation(input);
    let adjId: string | null = null;
    if (input.applyAdjustment && p.differenceMinor !== 0 && p.suggestedAdjustmentDirection) {
      const tx = await this.createTransaction({
        accountId: input.accountId,
        direction: p.suggestedAdjustmentDirection,
        type: 'ADJUSTMENT',
        amountMinor: p.suggestedAdjustmentAmountMinor,
        description: input.notes?.trim() || 'Ajuste de conciliación',
        transactionAt: Date.now(),
        sourceType: 'RECONCILIATION',
      });
      adjId = tx.id;
    }
    const rec: ReconciliationRecord = {
      id: makeId(),
      accountId: input.accountId,
      accountName: p.accountName,
      reconciledAt: Date.now(),
      realBalanceMinor: p.realBalanceMinor,
      calculatedBalanceMinor: p.calculatedBalanceMinor,
      differenceMinor: p.differenceMinor,
      adjustmentTransactionId: adjId,
      notes: input.notes?.trim() || null,
      createdAt: Date.now(),
    };
    this.reconciliations.unshift(rec);
    this.notifyListeners('transactionsChanged', {});
    return rec;
  }

  async getReconciliations(options?: { accountId?: string }): Promise<{ reconciliations: ReconciliationRecord[] }> {
    return {
      reconciliations: this.reconciliations.filter((r) => !options?.accountId || r.accountId === options.accountId),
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

  private enrichAccountWithBalanceAndCycle(account: Account, nowUtcMillis: number): Account {
    const balance = this.computeBalance(account);
    if (account.type !== 'CREDIT_CARD' || !account.billingClosingDay) {
      return {
        ...account,
        currentBalanceMinor: balance,
        statementBalanceMinor: null,
        statementCycleStartUtcMillis: null,
        statementCycleEndUtcMillis: null,
      };
    }
    const clampedDay = Math.max(1, Math.min(31, Math.trunc(account.billingClosingDay)));
    const p = bogotaDateParts(nowUtcMillis);
    const daysInMonth = (y: number, m: number) => new Date(Date.UTC(y, m + 1, 0)).getUTCDate();
    const thisClosingDay = Math.min(clampedDay, daysInMonth(p.year, p.month));
    let prevClosingYear = p.year;
    let prevClosingMonth = p.month;
    let prevClosingDay = thisClosingDay;
    let cycleEndYear = p.year;
    let cycleEndMonth = p.month;
    let cycleEndDay = thisClosingDay;

    if (p.day > thisClosingDay) {
      const next = new Date(Date.UTC(p.year, p.month + 1, 1));
      cycleEndYear = next.getUTCFullYear();
      cycleEndMonth = next.getUTCMonth();
      cycleEndDay = Math.min(clampedDay, daysInMonth(cycleEndYear, cycleEndMonth));
    } else {
      const prev = new Date(Date.UTC(p.year, p.month - 1, 1));
      prevClosingYear = prev.getUTCFullYear();
      prevClosingMonth = prev.getUTCMonth();
      prevClosingDay = Math.min(clampedDay, daysInMonth(prevClosingYear, prevClosingMonth));
    }

    const cycleStartUtcMillis = Date.UTC(prevClosingYear, prevClosingMonth, prevClosingDay + 1, 5, 0, 0, 0);
    const cycleEndUtcMillis = Date.UTC(cycleEndYear, cycleEndMonth, cycleEndDay + 1, 5, 0, 0, 0) - 1;
    const inCycle = this.transactions.filter(
      (t) =>
        t.accountId === account.id &&
        t.status === 'CONFIRMED' &&
        t.transactionAt >= cycleStartUtcMillis &&
        t.transactionAt <= cycleEndUtcMillis,
    );
    const charges = inCycle
      .filter((t) => t.direction === 'DEBIT' && t.type !== 'TRANSFER')
      .reduce((s, t) => s + t.amountMinor, 0);
    const refunds = inCycle
      .filter((t) => t.direction === 'CREDIT' && t.type === 'REFUND')
      .reduce((s, t) => s + t.amountMinor, 0);

    return {
      ...account,
      currentBalanceMinor: balance,
      statementBalanceMinor: Math.max(0, charges - refunds),
      statementCycleStartUtcMillis: cycleStartUtcMillis,
      statementCycleEndUtcMillis: cycleEndUtcMillis,
    };
  }
}

export const FinanceBridge = registerPlugin<FinanceBridgePlugin>('FinanceBridge', {
  web: () => new FinanceBridgeWeb(),
});
