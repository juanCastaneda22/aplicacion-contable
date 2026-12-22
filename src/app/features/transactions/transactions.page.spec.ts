import { TestBed } from '@angular/core/testing';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { TransactionsPage } from './transactions.page';

describe('TransactionsPage', () => {
  let webBridge: FinanceBridgeWeb;

  beforeEach(async () => {
    webBridge = new FinanceBridgeWeb();
    await TestBed.configureTestingModule({
      imports: [TransactionsPage],
      providers: [{ provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge }],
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
    expect(component.transactions()[0].status).toBe('REVERSED');
  });
});
