import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { IntegrationStatus } from '../../core/models/finance.models';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { FinanceBridgePlugin } from '../../core/plugins/finance-bridge.plugin';
import { OnboardingPage } from './onboarding.page';

describe('OnboardingPage', () => {
  let openSettingsSpy: ReturnType<typeof vi.fn>;

  beforeEach(async () => {
    openSettingsSpy = vi.fn(async () => {});
    const mockBridge: FinanceBridgePlugin = {
      getNotificationAccessStatus: vi.fn(async () => ({ granted: false, connected: false })),
      openNotificationSettings: openSettingsSpy,
      getIntegrationStatus: vi.fn(async (): Promise<IntegrationStatus> => ({
        banks: [
          {
            code: 'NEQUI',
            name: 'Nequi',
            enabled: true,
            packageVerified: false,
            validationStatus: 'PENDING_SAMPLES',
          },
          {
            code: 'NU',
            name: 'Nu',
            enabled: true,
            packageVerified: false,
            validationStatus: 'PENDING_SAMPLES',
          },
          {
            code: 'CAJA_SOCIAL',
            name: 'Banco Caja Social',
            enabled: true,
            packageVerified: false,
            validationStatus: 'PENDING_SAMPLES',
          },
        ],
      })),
      setEnabledBanks: vi.fn(),
      getTransactions: vi.fn(async () => ({ transactions: [] })),
      getAccounts: vi.fn(async () => ({ accounts: [] })),
      getDashboard: vi.fn(),
      createTransaction: vi.fn(),
      updateTransaction: vi.fn(),
      addListener: vi.fn(async () => ({ remove: async () => {} })),
    };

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
    expect(text).toContain('Registro automático');
    expect(text).toContain('Nequi');
    expect(text).toContain('Nu');
    expect(text).toContain('Banco Caja Social');
    expect(text).toContain('Pendiente de validación de formato');
    expect(text).toContain(
      'Tus datos permanecen en tu dispositivo. No solicitamos credenciales bancarias.',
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
});
