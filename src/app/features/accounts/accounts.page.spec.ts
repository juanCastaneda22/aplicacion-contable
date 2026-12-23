import { TestBed } from '@angular/core/testing';
import { AlertController } from '@ionic/angular/standalone';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { AccountsPage } from './accounts.page';

describe('AccountsPage', () => {
  let webBridge: FinanceBridgeWeb;
  let lastAlertButtons: Array<{ text: string; handler?: () => void }> = [];

  beforeEach(async () => {
    webBridge = new FinanceBridgeWeb();
    lastAlertButtons = [];
    const mockAlertCtrl = {
      create: async (opts: { buttons: Array<{ text: string; handler?: () => void }> }) => {
        lastAlertButtons = opts.buttons;
        return { present: async () => {} };
      },
    };
    await TestBed.configureTestingModule({
      imports: [AccountsPage],
      providers: [
        { provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge },
        { provide: AlertController, useValue: mockAlertCtrl },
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
  });
});
