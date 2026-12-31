import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { bankLabel, bankShortCode } from '../../shared/utils/format.utils';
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
    fixture.detectChanges();

    const s = component.summary()!;
    expect(s.availableCashMinor).toBe(150_000_000);
    expect(s.totalDebtMinor).toBe(35_000_000);
    expect(s.netWorthMinor).toBe(115_000_000);
    expect(s.incomeMinor).toBe(50_000_000);
    expect(s.expenseMinor).toBe(15_000_000);
    expect(s.netFlowMinor).toBe(35_000_000);
    expect(s.balanceLabel).toBe('Saldo registrado');
    // Networth card is visually retired while model preserves assets/liabilities/netWorth.
    expect(fixture.nativeElement.querySelector('.networth-card')).toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="annual-tax-card"]')).not.toBeNull();
  });

  it('shows guided empty state CTA when no accounts exist and handles load errors gracefully', async () => {
    const fixture = TestBed.createComponent(DashboardPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="empty-dashboard-cta"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="annual-tax-card"]')).toBeNull();

    vi.spyOn(webBridge, 'getDashboard').mockRejectedValueOnce(new Error('Fallo de prueba'));
    await component.loadDashboard();
    fixture.detectChanges();
    expect(component.loadError()).toBe('Fallo de prueba');
    expect(fixture.nativeElement.querySelector('[data-testid="dashboard-error-banner"]')).not.toBeNull();
  });

  it('computes annual 2026 bank inflows bar including archived accounts, excluding CASH, and exposes (i) info button without 1.040/720 UVT noise', async () => {
    const activeNu = await webBridge.createAccount({
      bankCode: 'NU',
      name: 'Cuenta Nu',
      type: 'SAVINGS',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });
    const cashAcc = await webBridge.createAccount({
      bankCode: 'CASH',
      name: 'Efectivo Billetera',
      type: 'CASH',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });
    const archivedNequi = await webBridge.createAccount({
      bankCode: 'NEQUI',
      name: 'Nequi Cerrado',
      type: 'DEPOSIT',
      initialBalanceMinor: 0,
      cutoffDate: Date.parse('2026-10-01T05:00:00.000Z'),
    });
    await webBridge.archiveAccount({ id: archivedNequi.id, archived: true });

    await webBridge.createTransaction({
      accountId: activeNu.id,
      direction: 'CREDIT',
      type: 'INCOME',
      amountMinor: 4_000_000_000, // $40.000.000
      description: 'Nómina',
      transactionAt: Date.parse('2026-06-15T15:00:00.000Z'),
    });
    await webBridge.createTransaction({
      accountId: cashAcc.id,
      direction: 'CREDIT',
      type: 'INCOME',
      amountMinor: 900_000_000, // $9.000.000 in CASH -> must NOT count in bank inflows
      description: 'Venta en efectivo',
      transactionAt: Date.parse('2026-06-16T15:00:00.000Z'),
    });
    await webBridge.createTransaction({
      accountId: archivedNequi.id,
      direction: 'CREDIT',
      type: 'INCOME',
      amountMinor: 2_000_000_000, // $20.000.000 on archived account before cutoff
      description: 'Honorarios',
      transactionAt: Date.parse('2026-03-10T15:00:00.000Z'),
    });
    await webBridge.createTransaction({
      accountId: activeNu.id,
      direction: 'CREDIT',
      type: 'TRANSFER',
      amountMinor: 1_500_000_000, // Own transfer: excluded from real income, included in bank consignments
      description: 'Traspaso propio',
      transactionAt: Date.parse('2026-06-20T15:00:00.000Z'),
    });
    await webBridge.createTransaction({
      accountId: activeNu.id,
      direction: 'CREDIT',
      type: 'REFUND',
      amountMinor: 200_000_000, // Refund: excluded from real income, included in bank credits
      description: 'Reembolso compra',
      transactionAt: Date.parse('2026-06-22T15:00:00.000Z'),
    });

    const fixture = TestBed.createComponent(DashboardPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();
    component.selectedYear.set(2026);
    component.selectedMonth.set(11);
    await component.loadDashboard();
    component.taxDetailsOpen.set(true);
    fixture.detectChanges();

    const tax = component.annualTaxSummary()!;
    expect(tax.taxYear).toBe(2026);
    expect(tax.declarationYear).toBe(2027);
    expect(tax.uvtVerified).toBe(true);
    expect(tax.thresholdMinor).toBe(7_332_360_000); // 1.400 * $52.374 COP
    expect(tax.totalIncomeMinor).toBe(6_000_000_000);
    expect(tax.excludedTransfersMinor).toBe(1_500_000_000);
    expect(tax.bankSelfTransfersCreditMinor).toBe(1_500_000_000);
    // Bank consignments include self-transfer + refund (excluding CASH): 40M + 20M + 15M + 2M = 77M > 73.3236M
    expect(tax.estimatedBankConsignmentsMinor).toBe(7_700_000_000);
    expect(tax.bankConsignmentsExceeded).toBe(true);
    expect(tax.exceededReference).toBe(false);

    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Topes de Renta 2026');
    expect(text).toContain('Referencia anual 1.400 UVT · cierra 31 dic 23:59');
    expect(text).toContain('Entradas bancarias (sin Efectivo)');
    expect(text).toContain('Consumos tarjeta de crédito');
    expect(text).toContain('transferencias entre cuentas del mismo titular');
    expect(text).toContain('no determina si estás obligado o no a declarar renta');
    expect(text.toLowerCase()).not.toContain('ingresos brutos');
    expect(text.toLowerCase()).not.toContain('renta líquida');
    expect(text).not.toContain('1.040');
    expect(text).not.toContain('720 UVT');

    const infoBtn = fixture.nativeElement.querySelector('[data-testid="annual-tax-info-btn"]') as HTMLElement;
    expect(infoBtn).not.toBeNull();
    expect(infoBtn.getAttribute('aria-label')).toBe('Cómo funcionan los topes de renta');
    expect(fixture.nativeElement.querySelectorAll('[role="progressbar"]').length).toBe(2);
    expect(fixture.nativeElement.querySelector('[data-testid="annual-tax-progressbar"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="credit-card-tax-progressbar"]')).not.toBeNull();
  });

  it('rolls over automatically to official 2027 UVT ($55.673 -> $77.942.200) and computes credit card consumption net of refunds excluding card payments', async () => {
    const activeCard = await webBridge.createAccount({
      bankCode: 'NU',
      name: 'Tarjeta Nu',
      type: 'CREDIT_CARD',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });
    const archivedCard = await webBridge.createAccount({
      bankCode: 'CAJA_SOCIAL',
      name: 'Tarjeta BCS Archivada',
      type: 'CREDIT_CARD',
      initialBalanceMinor: 0,
      cutoffDate: Date.parse('2027-06-01T05:00:00.000Z'),
    });
    await webBridge.archiveAccount({ id: archivedCard.id, archived: true });

    // Confirmed purchases on active + archived credit cards in 2027: $50M + $30M = $80M gross
    await webBridge.createTransaction({
      accountId: activeCard.id,
      direction: 'DEBIT',
      type: 'EXPENSE',
      amountMinor: 5_000_000_000, // $50.000.000
      description: 'Compra vuelos y equipos',
      transactionAt: Date.parse('2027-02-10T15:00:00.000Z'),
    });
    await webBridge.createTransaction({
      accountId: archivedCard.id,
      direction: 'DEBIT',
      type: 'EXPENSE',
      amountMinor: 3_000_000_000, // $30.000.000 before cutoff on archived card
      description: 'Compra clínica',
      transactionAt: Date.parse('2027-01-20T15:00:00.000Z'),
    });
    // Refund on credit card: -$5.000.000 -> net consumption = $75.000.000 (< $77.942.200)
    await webBridge.createTransaction({
      accountId: activeCard.id,
      direction: 'CREDIT',
      type: 'REFUND',
      amountMinor: 500_000_000, // $5.000.000
      description: 'Devolución comercio',
      transactionAt: Date.parse('2027-02-18T15:00:00.000Z'),
    });
    // Credit card payment (TRANSFER) -> must NOT reduce credit card consumption!
    await webBridge.createTransaction({
      accountId: activeCard.id,
      direction: 'CREDIT',
      type: 'TRANSFER',
      amountMinor: 4_000_000_000, // $40.000.000 abono a tarjeta
      description: 'Pago tarjeta de crédito',
      transactionAt: Date.parse('2027-02-25T15:00:00.000Z'),
    });
    // Pending & reversed purchases -> must NOT count
    await webBridge.createTransaction({
      accountId: activeCard.id,
      direction: 'DEBIT',
      type: 'EXPENSE',
      amountMinor: 1_000_000_000,
      description: 'Compra pendiente',
      status: 'PENDING',
      transactionAt: Date.parse('2027-02-26T15:00:00.000Z'),
    });
    const reversedTx = await webBridge.createTransaction({
      accountId: activeCard.id,
      direction: 'DEBIT',
      type: 'EXPENSE',
      amountMinor: 800_000_000,
      description: 'Compra anulada',
      transactionAt: Date.parse('2027-02-27T15:00:00.000Z'),
    });
    await webBridge.voidTransaction({ id: reversedTx.id });

    const fixture = TestBed.createComponent(DashboardPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();

    // Simulate viewing January 2027
    component.selectedYear.set(2027);
    component.selectedMonth.set(0);
    await component.loadDashboard();
    component.taxDetailsOpen.set(true);
    fixture.detectChanges();

    const tax2027 = component.annualTaxSummary()!;
    expect(tax2027.taxYear).toBe(2027);
    expect(tax2027.declarationYear).toBe(2028);
    expect(tax2027.uvtVerified).toBe(true);
    expect(tax2027.uvtValueMinor).toBe(5_567_300); // $55.673 COP
    expect(tax2027.thresholdMinor).toBe(7_794_220_000); // 1.400 * $55.673 = $77.942.200 COP
    expect(tax2027.normativeSource).toContain('Resolución DIAN 000045 del 23-12-2026');
    expect(tax2027.creditCardTransactionCount).toBe(2);
    expect(tax2027.creditCardRefundsMinor).toBe(500_000_000);
    expect(tax2027.creditCardConsumptionMinor).toBe(7_500_000_000); // $75.000.000 net
    expect(tax2027.creditCardRemainingMinor).toBe(294_220_000); // $2.942.200 remaining
    expect(tax2027.creditCardExceeded).toBe(false);

    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Topes de Renta 2027');
    expect(text).toContain('77.942.200');
    expect(text).toContain('75.000.000');
    expect(text).toContain('Compras con tarjeta de crédito: 2');
    expect(text).toContain('Devoluciones descontadas');
    expect(
      fixture.nativeElement
        .querySelector('[data-testid="credit-card-tax-percent"]')
        ?.classList.contains('warning'),
    ).toBe(true); // 96.2% >= 75% warning

    // Navigating back one month (Jan 2027 -> Dec 2026) switches automatically back to 2026 UVT
    await component.shiftMonth(-1);
    fixture.detectChanges();
    expect(component.selectedYear()).toBe(2026);
    expect(component.annualTaxSummary()!.taxYear).toBe(2026);
    expect(component.annualTaxSummary()!.thresholdMinor).toBe(7_332_360_000);

    // Format helpers for GOOGLE_WALLET display
    expect(bankLabel('GOOGLE_WALLET')).toBe('Google Wallet');
    expect(bankShortCode('GOOGLE_WALLET')).toBe('GW');
  });

  it('shows open pending count for tax year in R4 card and navigates to credit card consumption drill-down', async () => {
    await webBridge.createAccount({
      bankCode: 'NU',
      name: 'Tarjeta Nu',
      type: 'CREDIT_CARD',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });
    vi.spyOn(webBridge, 'getPendingNotificationEvents').mockResolvedValue({
      events: [
        {
          id: 'ev-2026-1',
          bankCode: 'NU',
          bankName: 'Nu',
          packageName: 'com.nu.production',
          sourceIdentifier: 'k-2026-1',
          detectedDirection: 'CREDIT',
          detectedType: 'INCOME',
          detectedAmountMinor: 5_000_000,
          suggestedAccountId: null,
          suggestedCategoryId: null,
          productHint: null,
          redactedSummary: 'Ingreso pendiente 2026',
          reference: null,
          reason: 'CONFIRMATION_REQUIRED',
          status: 'PENDING',
          resolvedTransactionId: null,
          notificationId: 1001,
          postedAtUtcMillis: Date.parse('2026-08-15T15:00:00.000Z'),
          missingFields: [],
        },
      ],
    });
    const router = TestBed.inject(Router);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    const fixture = TestBed.createComponent(DashboardPage);
    const component = fixture.componentInstance;
    component.selectedYear.set(2026);
    component.selectedMonth.set(7);
    await component.loadDashboard();
    component.taxDetailsOpen.set(true);
    fixture.detectChanges();

    expect(component.openPendingForTaxYear()).toBe(1);
    expect(
      fixture.nativeElement.querySelector('[data-testid="annual-tax-pending-warning"]')?.textContent,
    ).toContain('Hay 1 pendiente(s) sin confirmar en 2026');

    component.navigateToAnnualCreditCardConsumptions(2026);
    expect(navSpy).toHaveBeenCalledWith(['/tabs/transactions'], {
      queryParams: {
        accountType: 'CREDIT_CARD',
        types: 'EXPENSE,REFUND',
        status: 'CONFIRMED',
        fromDate: '2026-01-01',
        toDate: '2026-12-31',
        includeArchived: '1',
        resetFilters: '1',
      },
    });
  });
});
