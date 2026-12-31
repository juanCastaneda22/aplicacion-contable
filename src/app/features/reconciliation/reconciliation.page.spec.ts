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

  it('explains differences caused by pending movements and detects possible duplicates', async () => {
    const webBridge = new FinanceBridgeWeb();
    const acc = await webBridge.createAccount({
      bankCode: 'NU',
      name: 'Cuenta Nu',
      type: 'SAVINGS',
      initialBalanceMinor: 50_000_000,
      cutoffDate: 0,
    });
    const now = Date.now();
    await webBridge.createTransaction({
      accountId: acc.id,
      direction: 'DEBIT',
      type: 'EXPENSE',
      amountMinor: 5_000_000,
      description: 'Compra 1',
      transactionAt: now - 1000,
    });
    await webBridge.createTransaction({
      accountId: acc.id,
      direction: 'DEBIT',
      type: 'EXPENSE',
      amountMinor: 5_000_000,
      description: 'Compra 2 igual',
      transactionAt: now,
    });
    await webBridge.createTransaction({
      accountId: acc.id,
      direction: 'DEBIT',
      type: 'EXPENSE',
      amountMinor: 3_000_000,
      description: 'Pendiente',
      status: 'PENDING',
      transactionAt: now,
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
    comp.realBalanceInput = '370000';
    await comp.calculatePreview();
    fixture.detectChanges();

    const p = comp.preview()!;
    expect(p.differenceMinor).toBe(-3_000_000);
    expect(p.pendingAmountMinor).toBe(-3_000_000);
    expect(p.possibleDuplicateCount).toBe(1);
    expect(p.explanation).toContain('explican exactamente la diferencia');
    expect(fixture.nativeElement.querySelector('[data-testid="reconciliation-duplicates-hint"]')).not.toBeNull();
  });
});
