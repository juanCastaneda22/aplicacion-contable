import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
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

  it('renders required banks, privacy copy, capture health, and pending validation status', async () => {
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
    expect(text).toContain('Última notificación recibida');
    expect(text).toContain('Modo captura de muestras (local)');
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
    const updatedNequi = component.banks().find((b) => b.code === 'NEQUI')!;
    await component.onCheckboxChange(updatedNequi, false);

    expect(toggleSpy).toHaveBeenCalledTimes(1);
    expect(component.banks().find((b) => b.code === 'NEQUI')?.enabled).toBe(false);
  });

  it('shows stale warning and OEM battery guide when capture has no events for 7+ days', async () => {
    vi.spyOn(mockBridge, 'getCaptureHealth').mockResolvedValue({
      granted: true,
      connected: true,
      postNotificationsGranted: true,
      ignoringBatteryOptimizations: false,
      manufacturer: 'Samsung',
      lastNotificationAtUtcMillis: Date.now() - 10 * 86_400_000,
      daysSinceLastNotification: 10,
      status: 'STALE',
      batteryGuideTitle: 'Samsung (One UI)',
      batteryGuideSteps: 'Ajustes → Aplicaciones → Personal Finance → Batería → Sin restricciones.',
      isSimulated: false,
    });
    vi.spyOn(mockBridge, 'getNotificationAccessStatus').mockResolvedValue({
      granted: true,
      connected: true,
      postNotificationsGranted: true,
      isSimulated: false,
    });
    vi.spyOn(mockBridge, 'getIntegrationStatus').mockResolvedValue({
      isSimulated: false,
      banks: [],
    });

    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Han pasado 10 días sin recibir notificaciones bancarias');
    expect(text).toContain('Samsung (One UI)');
    expect(text).toContain('Configurar batería');
  });

  it('forwards legacy pendingEventId query param to /pending', async () => {
    const queryParams$ = new BehaviorSubject(
      convertToParamMap({ returnTo: '/tabs/settings', pendingEventId: 'ev-legacy' }),
    );
    TestBed.overrideProvider(ActivatedRoute, {
      useValue: { queryParamMap: queryParams$.asObservable() },
    });
    const router = TestBed.inject(Router);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(navSpy).toHaveBeenCalledWith(['/pending'], {
      queryParams: { pendingEventId: 'ev-legacy', returnTo: '/tabs/settings' },
      replaceUrl: true,
    });
  });

  it('toggles local sample capture session cleanly', async () => {
    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();

    const comp = fixture.componentInstance;
    expect(comp.sampleCaptureEnabled()).toBe(false);
    await comp.onSampleCaptureToggle(true);
    expect(comp.sampleCaptureEnabled()).toBe(true);
    await comp.onSampleCaptureToggle(false);
    expect(comp.sampleCaptureEnabled()).toBe(false);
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

  it('renders Google Wallet optional card and toggles opt-in config cleanly', async () => {
    vi.spyOn(mockBridge, 'getNotificationAccessStatus').mockResolvedValue({
      granted: true,
      connected: true,
      postNotificationsGranted: true,
      isSimulated: false,
    });
    vi.spyOn(mockBridge, 'getIntegrationStatus').mockResolvedValue({
      isSimulated: false,
      banks: [],
    });
    vi.spyOn(mockBridge, 'getGoogleWalletConfig').mockResolvedValue({
      enabled: false,
      packageName: 'com.google.android.apps.walletnfcrel',
      installed: true,
      formatValidated: false,
    });
    const setWalletSpy = vi
      .spyOn(mockBridge, 'setGoogleWalletConfig')
      .mockImplementation(async ({ enabled }) => ({
        enabled,
        packageName: 'com.google.android.apps.walletnfcrel',
        installed: true,
        formatValidated: false,
      }));

    const fixture = TestBed.createComponent(OnboardingPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const host = fixture.nativeElement as HTMLElement;
    const card = host.querySelector('[data-testid="google-wallet-card"]');
    expect(card).not.toBeNull();
    expect(host.querySelector('[data-testid="google-wallet-toggle"]')).not.toBeNull();

    const cardText = card?.textContent ?? '';
    expect(cardText).toContain('Google Wallet — Tarjetas de crédito (opcional)');
    expect(cardText).toContain('Pendientes');
    expect(cardText).toContain('Evita duplicados');
    expect(cardText).toContain('Pendiente de muestras reales');
    expect(cardText).toContain('App instalada · com.google.android.apps.walletnfcrel');

    const comp = fixture.componentInstance;
    expect(comp.googleWalletConfig().enabled).toBe(false);

    await comp.onGoogleWalletToggle(true);
    await comp.onGoogleWalletToggle(true); // duplicate value must not double-fire
    expect(setWalletSpy).toHaveBeenCalledTimes(1);
    expect(setWalletSpy).toHaveBeenCalledWith({ enabled: true });
    expect(comp.googleWalletConfig().enabled).toBe(true);

    await comp.onGoogleWalletToggle(false);
    expect(setWalletSpy).toHaveBeenCalledTimes(2);
    expect(comp.googleWalletConfig().enabled).toBe(false);
  });
});
