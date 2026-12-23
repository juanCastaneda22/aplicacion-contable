import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { ReconciliationPage } from './reconciliation.page';

describe('ReconciliationPage', () => {
  it('calculates difference and saves ADJUSTMENT without inflating income/expense', async () => {
    const webBridge = new FinanceBridgeWeb();
    const acc = await webBridge.createAccount({
      bankCode: 'NEQUI',
      name: 'Nequi',
      type: 'DEPOSIT',
      initialBalanceMinor: 84_500_000,
      cutoffDate: 0,
    });

    await TestBed.configureTestingModule({
      imports: [ReconciliationPage],
      providers: [
        provideRouter([]),
        { provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(ReconciliationPage);
    const comp = fixture.componentInstance;
    await comp.ngOnInit();

    comp.selectedAccountId = acc.id;
    comp.realBalanceInput = '850000';
    await comp.calculatePreview();

    expect(comp.preview()?.differenceMinor).toBe(500_000);

    comp.applyAdjustment = true;
    comp.notes = 'Diferencia verificada';
    await comp.confirmReconciliation();

    expect(comp.history()).toHaveLength(1);
    const dash = await webBridge.getDashboard({});
    expect(dash.availableCashMinor).toBe(85_000_000);
    expect(dash.incomeMinor).toBe(0);
    expect(dash.expenseMinor).toBe(0);
  });
});
