export type BankCode = 'NEQUI' | 'NU' | 'CAJA_SOCIAL' | 'CASH';

export type BankValidationStatus = 'VERIFIED' | 'PENDING_SAMPLES';

export type TransactionDirection = 'CREDIT' | 'DEBIT';

export type TransactionType = 'INCOME' | 'EXPENSE' | 'TRANSFER' | 'REFUND' | 'ADJUSTMENT';

export type TransactionStatus = 'PENDING' | 'CONFIRMED' | 'REVERSED' | 'REJECTED';

export type AccountType = 'SAVINGS' | 'DEPOSIT' | 'CREDIT_CARD' | 'CASH';

export type CategoryType = 'INCOME' | 'EXPENSE';

export interface NotificationAccessStatus {
  granted: boolean;
  connected: boolean;
  postNotificationsGranted?: boolean;
  isSimulated?: boolean;
}

export type CaptureHealthLevel = 'OK' | 'NO_EVENTS_YET' | 'STALE' | 'WARNING' | 'DISCONNECTED';

export interface CaptureHealthStatus {
  granted: boolean;
  connected: boolean;
  postNotificationsGranted: boolean;
  ignoringBatteryOptimizations: boolean;
  manufacturer: string;
  lastNotificationAtUtcMillis: number | null;
  daysSinceLastNotification: number | null;
  status: CaptureHealthLevel;
  batteryGuideTitle: string;
  batteryGuideSteps: string;
  isSimulated?: boolean;
}

export interface ObfuscatedNotificationSample {
  id: string;
  packageName: string;
  sourceType: 'BANK_APP' | 'SMS' | 'WALLET' | 'PENDING_REVIEW' | string;
  bankHint: string | null;
  titleTemplate: string;
  textTemplate: string;
  subTextTemplate: string;
  textLinesTemplates: string[];
  isGroupSummary: boolean;
  capturedAtUtcMillis: number;
  classifiedAs?: 'INCOME' | 'EXPENSE' | 'TRANSFER' | 'REFUND' | 'REJECTED' | string | null;
}

export interface AppSecuritySettings {
  appLockEnabled: boolean;
  graceSeconds: number;
  biometricAvailable: boolean;
  lastBackupAtUtcMillis: number | null;
  lastBackupSchemaVersion: number | null;
  currentSchemaVersion: number;
  daysSinceBackup: number | null;
  schemaUpgradedSinceBackup: boolean;
  backupReminderDue: boolean;
}

export interface SampleCaptureStatus {
  enabled: boolean;
  samples: ObfuscatedNotificationSample[];
}

export interface ExportBackupResult {
  ok?: boolean;
  cancelled?: boolean;
  fileName?: string;
  byteSize?: number;
  lastBackupAtUtcMillis?: number;
}

export interface ImportBackupResult {
  ok?: boolean;
  cancelled?: boolean;
  exportedAtUtcMillis?: number;
  accountsRestored?: number;
  transactionsRestored?: number;
  categoriesRestored?: number;
  pendingEventsRestored?: number;
}

export interface PendingNotificationEvent {
  id: string;
  bankCode: BankCode | string;
  bankName: string;
  packageName: string;
  sourceIdentifier: string;
  detectedDirection: TransactionDirection | null;
  detectedType: TransactionType | null;
  detectedAmountMinor: number | null;
  suggestedAccountId: string | null;
  suggestedCategoryId: string | null;
  productHint: string | null;
  redactedSummary: string;
  reference: string | null;
  reason: string;
  status: 'PENDING' | 'RESOLVED' | 'DISMISSED';
  resolvedTransactionId: string | null;
  notificationId: number;
  postedAtUtcMillis: number;
  missingFields: ('AMOUNT' | 'DIRECTION' | 'ACCOUNT')[];
  senderName?: string | null;
  isPossibleSelfTransfer?: boolean;
}

export interface ResolvePendingNotificationInput {
  id: string;
  amountMinor?: number;
  accountId?: string;
  direction?: TransactionDirection;
  type?: TransactionType;
  categoryId?: string;
  description?: string;
}

export interface ResolvePendingNotificationResult {
  status: 'RESOLVED' | 'STILL_MISSING_FIELDS';
  transactionId?: string;
  event: PendingNotificationEvent;
  missingFields?: ('AMOUNT' | 'DIRECTION' | 'ACCOUNT')[];
}

export interface SmsAppOption {
  packageName: string;
  installed: boolean;
}

export interface CajaSocialSmsConfig {
  enabled: boolean;
  smsPackage: string;
  senders: string[];
  availableApps: SmsAppOption[];
  formatValidated: boolean;
}

export interface GoogleWalletConfig {
  enabled: boolean;
  packageName: string;
  installed: boolean;
  formatValidated: boolean;
}

export interface BankIntegrationStatus {
  code: BankCode;
  name: string;
  enabled: boolean;
  packageVerified: boolean;
  packageInstalled?: boolean;
  rulesValidated?: boolean;
  validationStatus: BankValidationStatus;
  processedCount?: number;
  pendingCount?: number;
  lastOutcome?: string | null;
  lastReason?: string | null;
  lastEventAtUtcMillis?: number | null;
}

export interface IntegrationStatus {
  banks: BankIntegrationStatus[];
  isSimulated?: boolean;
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
  billingClosingDay?: number | null;
  paymentDueDay?: number | null;
  gmfEnabled?: boolean;
  statementBalanceMinor?: number | null;
  statementCycleStartUtcMillis?: number | null;
  statementCycleEndUtcMillis?: number | null;
}

export interface CreateAccount {
  bankCode: BankCode;
  name: string;
  type: AccountType;
  initialBalanceMinor: number;
  cutoffDate: number;
  currency?: 'COP';
  billingClosingDay?: number | null;
  paymentDueDay?: number | null;
  gmfEnabled?: boolean;
}

export interface UpdateAccount {
  id: string;
  bankCode?: BankCode;
  name?: string;
  type?: AccountType;
  initialBalanceMinor?: number;
  cutoffDate?: number;
  archived?: boolean;
  billingClosingDay?: number | null;
  paymentDueDay?: number | null;
  gmfEnabled?: boolean;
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
  limit?: number;
  offset?: number;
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

export interface BankAnnualIncomeBreakdown {
  bankCode: string;
  bankName: string;
  amountMinor: number;
  transactionCount: number;
}

export interface AnnualIncomeTaxSummary {
  taxYear: number;
  declarationYear: number;
  uvtVerified: boolean;
  uvtValueMinor: number | null;
  thresholdUvt: number;
  thresholdMinor: number | null;
  totalIncomeMinor: number;
  remainingMinor: number | null;
  progressPercent: number | null;
  exceededReference: boolean;
  confirmedIncomeCount: number;
  pendingIncomeCount: number;
  excludedTransfersMinor: number;
  excludedRefundsAndAdjustmentsMinor: number;
  bankSelfTransfersCreditMinor?: number;
  estimatedBankConsignmentsMinor?: number;
  bankConsignmentsRemainingMinor?: number | null;
  bankConsignmentsProgressPercent?: number | null;
  bankConsignmentsExceeded?: boolean;
  creditCardConsumptionMinor?: number;
  creditCardRefundsMinor?: number;
  creditCardTransactionCount?: number;
  creditCardRemainingMinor?: number | null;
  creditCardProgressPercent?: number | null;
  creditCardExceeded?: boolean;
  normativeSource: string;
  byBankBreakdown: BankAnnualIncomeBreakdown[];
}

export type RuleMatchType = 'EXACT' | 'CONTAINS' | 'REGEX';

export interface ClassificationRule {
  id: string;
  pattern: string;
  matchType: RuleMatchType;
  categoryId: string;
  priority: number;
  enabled: boolean;
}

export interface CreateClassificationRule {
  pattern: string;
  matchType?: RuleMatchType;
  categoryId: string;
  priority?: number;
}

export interface UpdateClassificationRule {
  id: string;
  pattern?: string;
  matchType?: RuleMatchType;
  categoryId?: string;
  priority?: number;
  enabled?: boolean;
}

export interface SuggestedTransfer {
  id: string;
  debitTransactionId: string;
  creditTransactionId: string;
  debitAccountId: string;
  creditAccountId: string;
  debitAccountName: string;
  creditAccountName: string;
  amountMinor: number;
  transactionAt: number;
  isCreditCardPayment: boolean;
  confidence: 'HIGH' | 'SUGGESTED';
  status: 'SUGGESTED' | 'CONFIRMED' | 'REJECTED';
}

export type StatementFormat = 'CSV' | 'PDF_NEQUI' | 'PDF_NU' | 'PDF_CAJA_SOCIAL' | 'XLSX';

export interface StatementImportInput {
  accountId: string;
  fileName: string;
  format: StatementFormat;
  contentBase64: string;
}

export interface StatementImportPreview {
  fileName: string;
  format: StatementFormat;
  fileHashSha256: string;
  alreadyImported: boolean;
  supported: boolean;
  errorMessage: string | null;
  totalFound: number;
  newCount: number;
  duplicateCount: number;
  pendingCount: number;
  newIncomeMinor: number;
  newExpenseMinor: number;
}

export interface ImportHistoryRecord {
  id: string;
  accountId: string;
  fileName: string;
  fileFormat: string;
  fileHashSha256: string;
  status: string;
  importedCount: number;
  createdAt: number;
}

export interface ReconciliationPreview {
  accountId: string;
  accountName: string;
  realBalanceMinor: number;
  calculatedBalanceMinor: number;
  differenceMinor: number;
  pendingTransactionsCount: number;
  suggestedAdjustmentDirection: TransactionDirection | null;
  suggestedAdjustmentAmountMinor: number;
  pendingAmountMinor?: number;
  openPendingEventsCount?: number;
  possibleDuplicateCount?: number;
  explanation?: string;
}

export interface ReconciliationRecord {
  id: string;
  accountId: string;
  accountName: string | null;
  reconciledAt: number;
  realBalanceMinor: number;
  calculatedBalanceMinor: number;
  differenceMinor: number;
  adjustmentTransactionId: string | null;
  notes: string | null;
  createdAt: number;
}

export type LocalAiModelState = 'NOT_INSTALLED' | 'DOWNLOADING' | 'READY' | 'ERROR';

export interface LocalAiStatus {
  aiEnabled: boolean;
  autoConfirmClearMovements: boolean;
  confidenceThreshold: number;
  wifiOnlyDownload: boolean;
  modelState: LocalAiModelState;
  modelFileName: string;
  modelFileSizeBytes: number;
  approxSizeMb: number;
  downloadProgress: number;
  hasSha256: boolean;
  lastError: string | null;
  cancelled?: boolean;
}

export interface UpdateLocalAiSettingsInput {
  aiEnabled?: boolean;
  autoConfirmClearMovements?: boolean;
  confidenceThreshold?: number;
  wifiOnlyDownload?: boolean;
}
