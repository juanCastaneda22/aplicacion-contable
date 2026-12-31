import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { AlertController, NavController } from '@ionic/angular/standalone';
import { BehaviorSubject } from 'rxjs';
import { vi } from 'vitest';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { PendingPage } from './pending.page';

describe('PendingPage', () => {
  let mockBridge: FinanceBridgeWeb;

  beforeEach(async () => {
    mockBridge = new FinanceBridgeWeb();
    await TestBed.configureTestingModule({
      imports: [PendingPage],
      providers: [
        provideRouter([]),
        { provide: FINANCE_BRIDGE_TOKEN, useValue: mockBridge },
      ],
    }).compileComponents();
  });

  it('deduplicates pending transactions that share sourceIdentifier with an open notification event', async () => {
    const ev = {
      id: 'ev-1',
      bankCode: 'NEQUI' as const,
      bankName: 'Nequi',
      packageName: 'com.nequi.MobileApp',
      sourceIdentifier: 'shared-src',
      detectedDirection: 'DEBIT' as const,
      detectedType: 'EXPENSE' as const,
      detectedAmountMinor: 1_000_000,
      suggestedAccountId: 'acc-1',
      suggestedCategoryId: null,
      productHint: null,
      redactedSummary: 'Envío por Nequi',
      reference: null,
      reason: 'MISSING_AMOUNT',
      status: 'PENDING' as const,
      resolvedTransactionId: null,
      notificationId: 10001,
      postedAtUtcMillis: Date.now(),
      missingFields: [],
    };
    const acc = await mockBridge.createAccount({
      bankCode: 'NEQUI',
      name: 'Nequi',
      type: 'DEPOSIT',
      initialBalanceMinor: 5_000_000,
      cutoffDate: 0,
    });
    await mockBridge.createTransaction({
      accountId: acc.id,
      direction: 'DEBIT',
      type: 'EXPENSE',
      amountMinor: 1_000_000,
      description: 'Envío duplicado',
      transactionAt: Date.now(),
      status: 'PENDING',
      sourceType: 'NOTIFICATION_ASSISTED',
      sourceIdentifier: 'shared-src',
    });
    await mockBridge.createTransaction({
      accountId: acc.id,
      direction: 'DEBIT',
      type: 'EXPENSE',
      amountMinor: 2_000_000,
      description: 'Pendiente aparte',
      transactionAt: Date.now(),
      status: 'PENDING',
      sourceType: 'MANUAL',
      sourceIdentifier: 'manual-only',
    });
    vi.spyOn(mockBridge, 'getPendingNotificationEvents').mockResolvedValue({ events: [ev] });

    const fixture = TestBed.createComponent(PendingPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    expect(comp.pendingEvents()).toHaveLength(1);
    expect(comp.unlinkedPendingTransactions()).toHaveLength(1);
    expect(comp.totalOpenCount()).toBe(2);
  });

  it('pre-fills and submits edited inflow fields including categoryId', async () => {
    const inflowEv = {
      id: 'ev-in-1',
      bankCode: 'NEQUI' as const,
      bankName: 'Nequi',
      packageName: 'com.nequi.MobileApp',
      sourceIdentifier: 'k-in-1',
      detectedDirection: 'CREDIT' as const,
      detectedType: 'INCOME' as const,
      detectedAmountMinor: 15_000_000,
      suggestedAccountId: 'acc-nequi',
      suggestedCategoryId: 'inc-otros',
      productHint: null,
      redactedSummary: 'Ingreso de Juan Pérez',
      senderName: 'Juan Pérez',
      isPossibleSelfTransfer: false,
      reference: 'ABC123',
      reason: 'CONFIRMATION_REQUIRED',
      status: 'PENDING' as const,
      resolvedTransactionId: null,
      notificationId: 10002,
      postedAtUtcMillis: Date.now(),
      missingFields: [] as ('AMOUNT' | 'DIRECTION' | 'ACCOUNT')[],
    };
    vi.spyOn(mockBridge, 'getPendingNotificationEvents').mockResolvedValue({ events: [inflowEv] });
    const resolveSpy = vi.spyOn(mockBridge, 'resolvePendingNotificationEvent').mockResolvedValue({
      status: 'RESOLVED',
      transactionId: 'tx-in-1',
      event: { ...inflowEv, status: 'RESOLVED' },
    });

    const fixture = TestBed.createComponent(PendingPage);
    fixture.detectChanges();
    await fixture.whenStable();

    const comp = fixture.componentInstance;
    comp.openCompleteModal(inflowEv);
    expect(comp.completeAmount).toBe('150.000');
    comp.completeType = 'TRANSFER';
    comp.onCompleteTypeChange();
    comp.completeDescription = 'Traspaso propio';
    comp.completeCategoryId = 'inc-adicionales';
    await comp.submitCompleteEvent();

    expect(resolveSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        id: 'ev-in-1',
        amountMinor: 15_000_000,
        description: 'Traspaso propio',
        type: 'TRANSFER',
        direction: 'CREDIT',
        accountId: 'acc-nequi',
        categoryId: 'inc-adicionales',
      }),
    );
  });

  it('auto-opens pendingEventId, strips param, and tracks dirty edits guard', async () => {
    const queryParams$ = new BehaviorSubject(
      convertToParamMap({ returnTo: '/tabs/settings', pendingEventId: 'ev-origin' }),
    );
    const pendingEv = {
      id: 'ev-origin',
      bankCode: 'NEQUI' as const,
      bankName: 'Nequi',
      packageName: 'com.nequi.MobileApp',
      sourceIdentifier: 'k-origin',
      detectedDirection: 'DEBIT' as const,
      detectedType: 'EXPENSE' as const,
      detectedAmountMinor: 2_500_000,
      suggestedAccountId: 'acc-nequi',
      suggestedCategoryId: null,
      productHint: null,
      redactedSummary: 'Pago café',
      reference: null,
      reason: 'CONFIRMATION_REQUIRED',
      status: 'PENDING' as const,
      resolvedTransactionId: null,
      notificationId: 10099,
      postedAtUtcMillis: Date.now(),
      missingFields: [] as ('AMOUNT' | 'DIRECTION' | 'ACCOUNT')[],
    };
    vi.spyOn(mockBridge, 'getPendingNotificationEvents').mockResolvedValue({ events: [pendingEv] });
    TestBed.overrideProvider(ActivatedRoute, {
      useValue: { queryParamMap: queryParams$.asObservable() },
    });
    const alertCtrl = TestBed.inject(AlertController);
    const createAlertSpy = vi.spyOn(alertCtrl, 'create').mockResolvedValue({
      present: vi.fn().mockResolvedValue(undefined),
    } as unknown as HTMLIonAlertElement);
    const router = TestBed.inject(Router);
    const stripSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const navCtrl = TestBed.inject(NavController);
    const navBackSpy = vi.spyOn(navCtrl, 'navigateBack').mockResolvedValue(true);

    const fixture = TestBed.createComponent(PendingPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    expect(comp.returnTo()).toBe('/tabs/settings');
    await vi.waitFor(() => {
      expect(comp.completingEvent()?.id).toBe('ev-origin');
    });
    expect(stripSpy).toHaveBeenCalledWith(
      [],
      expect.objectContaining({
        queryParams: { pendingEventId: null },
        queryParamsHandling: 'merge',
        replaceUrl: true,
      }),
    );

    comp.completeAmount = '30000';
    expect(comp.isReviewDirty()).toBe(true);
    void comp.reviewCanDismiss();
    await fixture.whenStable();
    expect(createAlertSpy).toHaveBeenCalledWith(
      expect.objectContaining({ header: 'Descartar cambios' }),
    );

    vi.spyOn(mockBridge, 'getPendingNotificationEvents').mockResolvedValue({ events: [] });
    vi.spyOn(mockBridge, 'resolvePendingNotificationEvent').mockResolvedValue({
      status: 'RESOLVED',
      transactionId: 'tx-origin',
      event: { ...pendingEv, status: 'RESOLVED' },
    });
    await comp.submitCompleteEvent();
    expect(navBackSpy).toHaveBeenCalledWith('/tabs/settings');
  });

  it('lists all active accounts when completing an external-bank OCR receipt with MISSING_AMOUNT', async () => {
    await mockBridge.createAccount({
      bankCode: 'NEQUI',
      name: 'Nequi Principal',
      type: 'DEPOSIT',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });
    await mockBridge.createAccount({
      bankCode: 'NU',
      name: 'Cuenta Nu',
      type: 'SAVINGS',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });
    const ocrMissingAmount = {
      id: 'ev-ocr-1',
      bankCode: 'BANCOLOMBIA',
      bankName: 'Bancolombia',
      packageName: 'com.personalfinance.receipt',
      sourceIdentifier: 'receipt:share-image:abcd1234',
      detectedDirection: 'DEBIT' as const,
      detectedType: 'EXPENSE' as const,
      detectedAmountMinor: null,
      suggestedAccountId: null,
      suggestedCategoryId: null,
      productHint: null,
      redactedSummary: 'Transferencia · Bancolombia (imagen)',
      reference: 'BC9988',
      reason: 'MISSING_AMOUNT',
      status: 'PENDING' as const,
      resolvedTransactionId: null,
      notificationId: 20001,
      postedAtUtcMillis: Date.now(),
      missingFields: ['AMOUNT', 'ACCOUNT'] as ('AMOUNT' | 'DIRECTION' | 'ACCOUNT')[],
    };
    vi.spyOn(mockBridge, 'getPendingNotificationEvents').mockResolvedValue({ events: [ocrMissingAmount] });

    const fixture = TestBed.createComponent(PendingPage);
    fixture.detectChanges();
    await fixture.whenStable();

    const comp = fixture.componentInstance;
    comp.openCompleteModal(ocrMissingAmount);
    expect(comp.accountsForCompletingBank()).toHaveLength(2);
  });

  it('saves obfuscated calibration sample only when opted in and classifies inline rule on confirm', async () => {
    const acc = await mockBridge.createAccount({
      bankCode: 'NEQUI',
      name: 'Nequi Principal',
      type: 'DEPOSIT',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });
    const ev = {
      id: 'ev-cal-1',
      bankCode: 'GOOGLE_WALLET',
      bankName: 'Google Wallet',
      packageName: 'com.google.android.apps.walletnfcrel',
      sourceIdentifier: 'wallet:1',
      detectedDirection: 'DEBIT' as const,
      detectedType: 'EXPENSE' as const,
      detectedAmountMinor: 4_500_000,
      suggestedAccountId: acc.id,
      suggestedCategoryId: null,
      productHint: null,
      redactedSummary: 'Café Juan Valdez $45.000',
      senderName: 'Juan Valdez',
      reference: null,
      reason: 'GOOGLE_WALLET_REVIEW',
      status: 'PENDING' as const,
      resolvedTransactionId: null,
      notificationId: 30001,
      postedAtUtcMillis: Date.now(),
      missingFields: [] as ('AMOUNT' | 'DIRECTION' | 'ACCOUNT')[],
    };
    vi.spyOn(mockBridge, 'getPendingNotificationEvents').mockResolvedValue({ events: [ev] });
    vi.spyOn(mockBridge, 'resolvePendingNotificationEvent').mockResolvedValue({
      status: 'RESOLVED',
      transactionId: 'tx-cal-1',
      event: { ...ev, status: 'RESOLVED' },
    });
    const calibSpy = vi.spyOn(mockBridge, 'recordPendingCalibrationSample');
    const ruleSpy = vi.spyOn(mockBridge, 'createClassificationRule');

    const fixture = TestBed.createComponent(PendingPage);
    fixture.detectChanges();
    await fixture.whenStable();

    const comp = fixture.componentInstance;
    comp.openCompleteModal(ev);
    expect(comp.shouldOfferCalibration(ev)).toBe(true);
    comp.completeCategoryId = 'exp-alimentacion';
    expect(comp.inlineRuleSuggestion()?.pattern).toBe('Juan Valdez');
    comp.rememberCategoryRule = true;
    comp.saveObfuscatedSample = true;

    await comp.submitCompleteEvent();

    expect(ruleSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        pattern: 'Juan Valdez',
        matchType: 'CONTAINS',
        categoryId: 'exp-alimentacion',
      }),
    );
    expect(calibSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        packageName: 'com.google.android.apps.walletnfcrel',
        classifiedAs: 'EXPENSE',
      }),
    );
  });

  it('promotes self-transfer confirmation for POSSIBLE_TRANSFER events and batch-approves only ready drafts', async () => {
    const acc = await mockBridge.createAccount({
      bankCode: 'NEQUI',
      name: 'Nequi Principal',
      type: 'DEPOSIT',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });
    const readyEv = {
      id: 'ev-ready-1',
      bankCode: 'NEQUI',
      bankName: 'Nequi',
      packageName: 'com.nequi.MobileApp',
      sourceIdentifier: 'k-ready',
      detectedDirection: 'DEBIT' as const,
      detectedType: 'EXPENSE' as const,
      detectedAmountMinor: 1_200_000,
      suggestedAccountId: acc.id,
      suggestedCategoryId: 'exp-alimentacion',
      productHint: null,
      redactedSummary: 'Compra D1',
      reference: null,
      reason: 'CONFIRMATION_REQUIRED',
      status: 'PENDING' as const,
      resolvedTransactionId: null,
      notificationId: 30002,
      postedAtUtcMillis: Date.now(),
      missingFields: [] as ('AMOUNT' | 'DIRECTION' | 'ACCOUNT')[],
    };
    const transferEv = {
      ...readyEv,
      id: 'ev-transfer-1',
      sourceIdentifier: 'k-transfer',
      detectedDirection: 'CREDIT' as const,
      detectedType: 'INCOME' as const,
      suggestedCategoryId: null,
      reason: 'POSSIBLE_TRANSFER',
      isPossibleSelfTransfer: true,
      redactedSummary: 'Traspaso desde Nu',
      notificationId: 30003,
    };
    const incompleteEv = {
      ...readyEv,
      id: 'ev-incomplete-1',
      sourceIdentifier: 'k-inc',
      detectedAmountMinor: null,
      reason: 'MISSING_AMOUNT',
      missingFields: ['AMOUNT'] as ('AMOUNT' | 'DIRECTION' | 'ACCOUNT')[],
      notificationId: 30004,
    };
    vi.spyOn(mockBridge, 'getPendingNotificationEvents').mockResolvedValue({
      events: [readyEv, transferEv, incompleteEv],
    });
    const resolveSpy = vi.spyOn(mockBridge, 'resolvePendingNotificationEvent').mockResolvedValue({
      status: 'RESOLVED',
      transactionId: 'tx-batch-1',
      event: { ...readyEv, status: 'RESOLVED' },
    });

    const fixture = TestBed.createComponent(PendingPage);
    fixture.detectChanges();
    await fixture.whenStable();

    const comp = fixture.componentInstance;
    expect(comp.readyDraftEvents().map((e) => e.id)).toEqual(['ev-ready-1']);

    await comp.approveReadyDrafts();
    expect(resolveSpy).toHaveBeenCalledTimes(1);
    expect(resolveSpy).toHaveBeenCalledWith(expect.objectContaining({ id: 'ev-ready-1' }));

    comp.openCompleteModal(transferEv);
    await comp.confirmAsSelfTransfer();
    expect(resolveSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ id: 'ev-transfer-1', type: 'TRANSFER', direction: 'CREDIT' }),
    );
  });
});
