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
