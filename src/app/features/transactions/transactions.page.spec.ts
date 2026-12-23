import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AlertController } from '@ionic/angular/standalone';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { TransactionsPage } from './transactions.page';

describe('TransactionsPage', () => {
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
      imports: [TransactionsPage],
      providers: [
        provideRouter([]),
        { provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge },
        { provide: AlertController, useValue: mockAlertCtrl },
      ],
    }).compileComponents();
  });

  it('creates, filters, and voids transactions logically', async () => {
    const acc = await webBridge.createAccount({
      bankCode: 'NEQUI',
      name: 'Nequi Personal',
      type: 'DEPOSIT',
      initialBalanceMinor: 50_000_000,
      cutoffDate: 0,
    });

    const fixture = TestBed.createComponent(TransactionsPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();

    component.openCreate();
    component.formAccountId = acc.id;
    component.formType = 'EXPENSE';
    component.formDirection = 'DEBIT';
    component.formAmount = '85000';
    component.formDescription = 'Compra supermercado';
    await component.saveTransaction();

    expect(component.transactions()).toHaveLength(1);
    expect(component.transactions()[0].amountMinor).toBe(8_500_000);

    await component.onSearch('gasolina');
    expect(component.transactions()).toHaveLength(0);

    await component.onSearch('');
    await component.onVoid(component.transactions()[0]);
    const voidBtn = lastAlertButtons.find((b) => b.text === 'Anular');
    expect(voidBtn).toBeDefined();
    voidBtn?.handler?.();
    await fixture.whenStable();
    await component.loadTransactions();
    expect(component.transactions()[0].status).toBe('REVERSED');
  });
});
