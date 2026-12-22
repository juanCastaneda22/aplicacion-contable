import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { DashboardPage } from './dashboard.page';

describe('DashboardPage', () => {
  let webBridge: FinanceBridgeWeb;

  beforeEach(async () => {
    webBridge = new FinanceBridgeWeb();
    // jsdom lacks canvas 2D context implementation.
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(null);

    await TestBed.configureTestingModule({
      imports: [DashboardPage],
      providers: [
        provideRouter([]),
        { provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge },
      ],
    }).compileComponents();
  });

  it('computes KPIs reactively for income, net expense, credit card debt, and net worth', async () => {
    const savings = await webBridge.createAccount({
      bankCode: 'NU',
      name: 'Cuenta Nu',
      type: 'SAVINGS',
      initialBalanceMinor: 100_000_000,
      cutoffDate: 0,
    });
    const card = await webBridge.createAccount({
      bankCode: 'NU',
      name: 'Tarjeta Nu',
      type: 'CREDIT_CARD',
      initialBalanceMinor: 20_000_000,
      cutoffDate: 0,
    });

    const now = Date.now();
    await webBridge.createTransaction({
      accountId: savings.id,
      direction: 'CREDIT',
      type: 'INCOME',
      amountMinor: 50_000_000,
      description: 'Salario',
      transactionAt: now,
    });
    await webBridge.createTransaction({
      accountId: card.id,
      categoryId: 'exp-alimentacion',
      direction: 'DEBIT',
      type: 'EXPENSE',
      amountMinor: 15_000_000,
      description: 'Mercado',
      transactionAt: now,
    });

    const fixture = TestBed.createComponent(DashboardPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();

    const s = component.summary()!;
    expect(s.availableCashMinor).toBe(150_000_000);
    expect(s.totalDebtMinor).toBe(35_000_000);
    expect(s.netWorthMinor).toBe(115_000_000);
    expect(s.incomeMinor).toBe(50_000_000);
    expect(s.expenseMinor).toBe(15_000_000);
    expect(s.netFlowMinor).toBe(35_000_000);
    expect(s.balanceLabel).toBe('Saldo registrado');
  });
});
