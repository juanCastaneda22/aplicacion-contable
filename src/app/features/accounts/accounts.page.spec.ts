import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AlertController, ToastController } from '@ionic/angular/standalone';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { AccountsPage } from './accounts.page';

describe('AccountsPage', () => {
  let webBridge: FinanceBridgeWeb;
  let lastAlertButtons: Array<{ text: string; role?: string; handler?: () => void }> = [];
  let nextAlertDismissRole: string | undefined;
  let toastMessages: string[] = [];

  beforeEach(async () => {
    webBridge = new FinanceBridgeWeb();
    lastAlertButtons = [];
    nextAlertDismissRole = undefined;
    toastMessages = [];
    const mockAlertCtrl = {
      create: async (opts: { buttons: Array<{ text: string; role?: string; handler?: () => void }> }) => {
        lastAlertButtons = opts.buttons;
        return {
          present: async () => {},
          onDidDismiss: async () => ({ role: nextAlertDismissRole }),
        };
      },
    };
    const mockToastCtrl = {
      create: async (opts: { message: string }) => {
        toastMessages.push(opts.message);
        return { present: async () => {} };
      },
    };
    await TestBed.configureTestingModule({
      imports: [AccountsPage],
      providers: [
        provideRouter([]),
        { provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge },
        { provide: AlertController, useValue: mockAlertCtrl },
        { provide: ToastController, useValue: mockToastCtrl },
      ],
    }).compileComponents();
  });

  it('creates, displays, and archives an account while keeping history accessible', async () => {
    const fixture = TestBed.createComponent(AccountsPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();
    fixture.detectChanges();

    component.openCreate();
    component.formBank = 'NU';
    component.formType = 'SAVINGS';
    component.formName = 'Cuenta Nu Ahorros';
    component.formInitialBalance = '3500000';
    await component.saveAccount();
    fixture.detectChanges();

    expect(component.accounts()).toHaveLength(1);
    expect(component.accounts()[0].currentBalanceMinor).toBe(350_000_000);

    await component.onToggleArchive(component.accounts()[0]);
    const archiveBtn = lastAlertButtons.find((b) => b.text === 'Archivar');
    expect(archiveBtn).toBeDefined();
    archiveBtn?.handler?.();
    await fixture.whenStable();
    await component.loadAccounts();
    expect(component.accounts()).toHaveLength(0);

    await component.onToggleArchived(true);
    expect(component.accounts()).toHaveLength(1);
    expect(component.accounts()[0].archived).toBe(true);
    expect(toastMessages).toContain('Cuenta creada');
    expect(toastMessages).toContain('Cuenta archivada');
  });

  it('guards unsaved changes and detects archived-only accounts', async () => {
    const fixture = TestBed.createComponent(AccountsPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();

    component.openCreate();
    expect(await component.canDismissModal()).toBe(true);

    component.formName = 'Sin guardar';
    expect(component.isFormDirty()).toBe(true);
    nextAlertDismissRole = 'cancel';
    expect(await component.canDismissModal()).toBe(false);
    nextAlertDismissRole = 'destructive';
    expect(await component.canDismissModal()).toBe(true);

    const acc = await webBridge.createAccount({
      bankCode: 'NEQUI',
      name: 'Archivada',
      type: 'DEPOSIT',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });
    await webBridge.archiveAccount({ id: acc.id, archived: true });
    await component.loadAccounts();
    expect(component.accounts()).toHaveLength(0);
    expect(component.hasArchivedAccounts()).toBe(true);
  });

  it('supports creating a manual Efectivo (CASH) wallet account', async () => {
    const fixture = TestBed.createComponent(AccountsPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();

    component.openCreate();
    component.onBankPicked('CASH');
    expect(component.formType).toBe('CASH');
    component.formName = 'Billetera efectivo';
    component.formInitialBalance = '250000';
    await component.saveAccount();

    expect(component.accounts()).toHaveLength(1);
    expect(component.accounts()[0].bankCode).toBe('CASH');
    expect(component.accounts()[0].type).toBe('CASH');
    expect(component.accounts()[0].currentBalanceMinor).toBe(25_000_000);
  });
});
