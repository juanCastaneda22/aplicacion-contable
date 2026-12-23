import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { OnboardingPage } from './onboarding.page';

describe('OnboardingPage', () => {
  let mockBridge: FinanceBridgeWeb;
  let openSettingsSpy: ReturnType<typeof vi.spyOn>;

  beforeEach(async () => {
    mockBridge = new FinanceBridgeWeb();
    openSettingsSpy = vi.spyOn(mockBridge, 'openNotificationSettings').mockResolvedValue(undefined);

    await TestBed.configureTestingModule({
      imports: [OnboardingPage],
      providers: [
        provideRouter([]),
        { provide: FINANCE_BRIDGE_TOKEN, useValue: mockBridge },
      ],
    }).compileComponents();
  });

  it('renders required banks, privacy copy, and pending validation status', async () => {
    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Bancos y notificaciones');
    expect(text).toContain('Nequi');
    expect(text).toContain('Nu');
    expect(text).toContain('Banco Caja Social');
    expect(text).toContain('Pendiente de validación de formato');
    expect(text).toContain('Simulación web');
    expect(text).toContain('Falta validar el formato');
    expect(text).toContain(
      'Tus datos permanecen en tu dispositivo. No solicitamos credenciales bancarias.',
    );
  });

  it('toggles bank exactly once on checkbox change without double firing', async () => {
    const toggleSpy = vi.spyOn(mockBridge, 'setEnabledBanks');
    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const component = fixture.componentInstance;
    const nequi = component.banks().find((b) => b.code === 'NEQUI')!;
    await component.onCheckboxChange(nequi, false);
    // Calling again with same state should be a no-op
    const updatedNequi = component.banks().find((b) => b.code === 'NEQUI')!;
    await component.onCheckboxChange(updatedNequi, false);

    expect(toggleSpy).toHaveBeenCalledTimes(1);
    expect(component.banks().find((b) => b.code === 'NEQUI')?.enabled).toBe(false);
  });

  it('shows go-dashboard primary CTA when notification access is granted', async () => {
    vi.spyOn(mockBridge, 'getNotificationAccessStatus').mockResolvedValue({
      granted: true,
      connected: true,
      isSimulated: false,
    });
    vi.spyOn(mockBridge, 'getIntegrationStatus').mockResolvedValue({
      isSimulated: false,
      banks: [
        {
          code: 'NEQUI',
          name: 'Nequi',
          enabled: true,
          packageVerified: true,
          packageInstalled: true,
          rulesValidated: false,
          validationStatus: 'PENDING_SAMPLES',
        },
      ],
    });
    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Ir al resumen');
    expect(text).toContain('Sugerencias asistidas · Formatos por validar');
  });

  it('requests POST_NOTIFICATIONS permission when missing on Android', async () => {
    vi.spyOn(mockBridge, 'getNotificationAccessStatus').mockResolvedValue({
      granted: true,
      connected: true,
      postNotificationsGranted: false,
      isSimulated: false,
    });
    vi.spyOn(mockBridge, 'getIntegrationStatus').mockResolvedValue({
      isSimulated: false,
      banks: [],
    });
    const reqSpy = vi
      .spyOn(mockBridge, 'requestPostNotificationsPermission')
      .mockResolvedValue({ granted: true });

    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const btn = (fixture.nativeElement as HTMLElement).querySelector(
      '[data-testid="request-post-notif-btn"]',
    ) as HTMLElement;
    expect(btn).not.toBeNull();
    btn.click();

    expect(reqSpy).toHaveBeenCalledTimes(1);
  });

  it('submits selected categoryId when resolving a pending notification event', async () => {
    const pendingEv = {
      id: 'ev-1',
      bankCode: 'NEQUI' as const,
      bankName: 'Nequi',
      packageName: 'com.nequi.MobileApp',
      sourceIdentifier: 'k-1',
      detectedDirection: 'DEBIT' as const,
      detectedType: 'EXPENSE' as const,
      detectedAmountMinor: null,
      suggestedAccountId: 'acc-1',
      suggestedCategoryId: null,
      productHint: null,
      redactedSummary: 'Enviaste dinero',
      reference: null,
      reason: 'MISSING_AMOUNT',
      status: 'PENDING' as const,
      resolvedTransactionId: null,
      notificationId: 10001,
      postedAtUtcMillis: Date.now(),
      missingFields: ['AMOUNT' as const],
    };
    vi.spyOn(mockBridge, 'getPendingNotificationEvents').mockResolvedValue({ events: [pendingEv] });
    const resolveSpy = vi.spyOn(mockBridge, 'resolvePendingNotificationEvent').mockResolvedValue({
      status: 'RESOLVED',
      transactionId: 'tx-1',
      event: { ...pendingEv, status: 'RESOLVED' },
    });

    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp.openCompleteModal(pendingEv);
    comp.completeAmount = '50000';
    comp.completeCategoryId = 'exp-alimentacion';
    await comp.submitCompleteEvent();

    expect(resolveSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        id: 'ev-1',
        amountMinor: 5_000_000,
        categoryId: 'exp-alimentacion',
      }),
    );
  });

  it('pre-fills and submits edited inflow fields including description, account, type and category', async () => {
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

    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp.openCompleteModal(inflowEv);
    expect(comp.completeAmount).toBe('150.000');
    expect(comp.completeDescription).toBe('Ingreso de Juan Pérez');
    expect(comp.completeAccountId).toBe('acc-nequi');
    expect(comp.completeType).toBe('INCOME');

    comp.completeType = 'TRANSFER';
    comp.onCompleteTypeChange();
    comp.completeDescription = 'Traspaso desde mi otra cuenta';
    comp.completeCategoryId = 'inc-adicionales';
    await comp.submitCompleteEvent();

    expect(resolveSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        id: 'ev-in-1',
        amountMinor: 15_000_000,
        description: 'Traspaso desde mi otra cuenta',
        type: 'TRANSFER',
        direction: 'CREDIT',
        accountId: 'acc-nequi',
        categoryId: 'inc-adicionales',
      }),
    );
  });

  it('opens native notification settings when button is clicked', async () => {
    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const btn = (fixture.nativeElement as HTMLElement).querySelector(
      '[data-testid="enable-notifications-btn"]',
    ) as HTMLElement;
    btn.click();

    expect(openSettingsSpy).toHaveBeenCalledTimes(1);
  });

  it('uses returnTo query param for exit label and does not auto-redirect when missing accounts remain', async () => {
    const { ActivatedRoute, Router, convertToParamMap } = await import('@angular/router');
    const { NavController } = await import('@ionic/angular/standalone');
    const { BehaviorSubject } = await import('rxjs');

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
    vi.spyOn(mockBridge, 'getAccounts').mockResolvedValue({ accounts: [] });

    TestBed.overrideProvider(ActivatedRoute, {
      useValue: { queryParamMap: queryParams$.asObservable() },
    });
    const navCtrl = TestBed.inject(NavController);
    const navBackSpy = vi.spyOn(navCtrl, 'navigateBack').mockResolvedValue(true);
    const router = TestBed.inject(Router);
    const stripSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    expect(comp.returnTo()).toBe('/tabs/settings');
    expect(comp.exitButtonLabel()).toBe('Volver a Más');
    expect(comp.completingEvent()?.id).toBe('ev-origin');
    expect(stripSpy).toHaveBeenCalledWith(
      [],
      expect.objectContaining({
        queryParams: { pendingEventId: null },
        queryParamsHandling: 'merge',
        replaceUrl: true,
      }),
    );

    // Since no active account exists for Nequi, review modal exposes missing account warning
    expect(comp.accountsForCompletingBank()).toHaveLength(0);

    // Resolving event while missingAccountsBanks().length > 0 must NOT auto-redirect
    vi.spyOn(mockBridge, 'getPendingNotificationEvents').mockResolvedValue({ events: [] });
    vi.spyOn(mockBridge, 'resolvePendingNotificationEvent').mockResolvedValue({
      status: 'RESOLVED',
      transactionId: 'tx-origin',
      event: { ...pendingEv, status: 'RESOLVED' },
    });
    comp.completeAccountId = 'acc-nequi';
    await comp.submitCompleteEvent();
    expect(navBackSpy).not.toHaveBeenCalled();

    comp.onNavigateExit();
    expect(navBackSpy).toHaveBeenCalledWith('/tabs/settings');
  });

  it('tracks dirty state in review modal and prompts before discarding edits', async () => {
    const { AlertController } = await import('@ionic/angular/standalone');
    const pendingEv = {
      id: 'ev-dirty',
      bankCode: 'NEQUI' as const,
      bankName: 'Nequi',
      packageName: 'com.nequi.MobileApp',
      sourceIdentifier: 'k-dirty',
      detectedDirection: 'DEBIT' as const,
      detectedType: 'EXPENSE' as const,
      detectedAmountMinor: 1_000_000,
      suggestedAccountId: 'acc-1',
      suggestedCategoryId: null,
      productHint: null,
      redactedSummary: 'Compra tienda',
      reference: null,
      reason: 'CONFIRMATION_REQUIRED',
      status: 'PENDING' as const,
      resolvedTransactionId: null,
      notificationId: 10100,
      postedAtUtcMillis: Date.now(),
      missingFields: [] as ('AMOUNT' | 'DIRECTION' | 'ACCOUNT')[],
    };

    const alertCtrl = TestBed.inject(AlertController);
    const createAlertSpy = vi.spyOn(alertCtrl, 'create').mockResolvedValue({
      present: vi.fn().mockResolvedValue(undefined),
    } as unknown as HTMLIonAlertElement);

    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();

    const comp = fixture.componentInstance;
    comp.openCompleteModal(pendingEv);
    expect(comp.isReviewDirty()).toBe(false);

    comp.completeAmount = '25000';
    expect(comp.isReviewDirty()).toBe(true);

    // Calling canDismiss should open confirmation alert when dirty
    void comp.reviewCanDismiss();
    await fixture.whenStable();
    expect(createAlertSpy).toHaveBeenCalledWith(
      expect.objectContaining({ header: 'Descartar cambios' }),
    );
  });
});
