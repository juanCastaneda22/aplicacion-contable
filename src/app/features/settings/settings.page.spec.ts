import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AlertController, ToastController } from '@ionic/angular/standalone';
import { vi } from 'vitest';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { SettingsPage } from './settings.page';

describe('SettingsPage', () => {
  let webBridge: FinanceBridgeWeb;
  let lastAlertButtons: Array<{ text: string; role?: string; handler?: () => void }> = [];
  let toastMessages: string[] = [];

  beforeEach(async () => {
    webBridge = new FinanceBridgeWeb();
    lastAlertButtons = [];
    toastMessages = [];
    const mockAlertCtrl = {
      create: async (opts: { buttons: Array<{ text: string; role?: string; handler?: () => void }> }) => {
        lastAlertButtons = opts.buttons;
        return { present: async () => {} };
      },
    };
    const mockToastCtrl = {
      create: async (opts: { message: string }) => {
        toastMessages.push(opts.message);
        return { present: async () => {} };
      },
    };

    await TestBed.configureTestingModule({
      imports: [SettingsPage],
      providers: [
        provideRouter([]),
        { provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge },
        { provide: AlertController, useValue: mockAlertCtrl },
        { provide: ToastController, useValue: mockToastCtrl },
      ],
    }).compileComponents();
  });

  it('creates, edits, toggles, validates conflicts/regex, and deletes classification rules', async () => {
    const fixture = TestBed.createComponent(SettingsPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();
    fixture.detectChanges();

    const initialCount = component.rules().length;
    expect(initialCount).toBe(3);

    // Create new rule
    component.openCreateRule();
    component.rulePattern = 'Terpel';
    component.ruleMatchType = 'CONTAINS';
    component.ruleCategoryId = 'exp-transporte';
    component.rulePriority = 85;
    await component.saveRule();
    expect(component.rules()).toHaveLength(initialCount + 1);
    expect(toastMessages).toContain('Regla creada');

    // Prevent duplicate pattern + matchType conflict
    component.openCreateRule();
    component.rulePattern = 'terpel';
    component.ruleMatchType = 'CONTAINS';
    component.ruleCategoryId = 'exp-transporte';
    await component.saveRule();
    expect(component.ruleError()).toContain('Ya existe una regla');

    // Reject invalid regex
    component.rulePattern = '[unclosed';
    component.ruleMatchType = 'REGEX';
    await component.saveRule();
    expect(component.ruleError()).toContain('expresión regular');
    component.closeRuleModal();

    // Toggle rule enabled state
    const terpelRule = component.rules().find((r) => r.pattern === 'Terpel')!;
    await component.onToggleRuleEnabled(terpelRule, false);
    expect(component.rules().find((r) => r.id === terpelRule.id)?.enabled).toBe(false);

    // Edit and delete rule
    component.openEditRule(component.rules().find((r) => r.id === terpelRule.id)!);
    component.rulePattern = 'Estación Terpel';
    await component.saveRule();
    expect(component.rules().some((r) => r.pattern === 'Estación Terpel')).toBe(true);

    component.openEditRule(component.rules().find((r) => r.id === terpelRule.id)!);
    await component.confirmDeleteRule();
    const deleteBtn = lastAlertButtons.find((b) => b.text === 'Eliminar');
    expect(deleteBtn).toBeDefined();
    deleteBtn?.handler?.();
    await vi.waitFor(() => {
      expect(component.rules().some((r) => r.id === terpelRule.id)).toBe(false);
    });
  });

  it('toggles biometric UI lock with grace period and displays passive backup reminder banner', async () => {
    vi.spyOn(webBridge, 'getAppSecuritySettings').mockResolvedValueOnce({
      appLockEnabled: false,
      graceSeconds: 60,
      biometricAvailable: true,
      lastBackupAtUtcMillis: Date.now() - 40 * 86_400_000,
      lastBackupSchemaVersion: 4,
      currentSchemaVersion: 5,
      daysSinceBackup: 40,
      schemaUpgradedSinceBackup: true,
      backupReminderDue: true,
    });
    const setLockSpy = vi.spyOn(webBridge, 'setAppLockSettings');

    const fixture = TestBed.createComponent(SettingsPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();
    fixture.detectChanges();

    const banner = fixture.nativeElement.querySelector('[data-testid="backup-reminder-banner"]') as HTMLElement;
    expect(banner).not.toBeNull();
    expect(banner.textContent).toContain('actualizó (v5)');

    await component.onToggleAppLock(true);
    expect(setLockSpy).toHaveBeenCalledWith({ enabled: true, graceSeconds: 60 });

    await component.onGraceSecondsChange(300);
    expect(setLockSpy).toHaveBeenCalledWith({ enabled: true, graceSeconds: 300 });
  });

  it('manages local Qwen3-1.7B AI model download, toggles, and deletion', async () => {
    const fixture = TestBed.createComponent(SettingsPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();
    fixture.detectChanges();

    expect(component.localAiStatus()?.modelState).toBe('NOT_INSTALLED');
    expect(component.localAiStatus()?.autoConfirmClearMovements).toBe(false);

    await component.onDownloadLocalAiModel();
    expect(component.localAiStatus()?.modelState).toBe('READY');

    await component.onToggleLocalAiEnabled(true);
    expect(component.localAiStatus()?.aiEnabled).toBe(true);

    await component.onToggleAutoConfirmClear(true);
    expect(component.localAiStatus()?.autoConfirmClearMovements).toBe(true);

    await component.onDeleteLocalAiModel();
    const deleteBtn = lastAlertButtons.find((b) => b.text === 'Eliminar');
    expect(deleteBtn).toBeDefined();
    deleteBtn?.handler?.();
    await vi.waitFor(() => {
      expect(component.localAiStatus()?.modelState).toBe('NOT_INSTALLED');
      expect(component.localAiStatus()?.aiEnabled).toBe(false);
    });
  });
});
