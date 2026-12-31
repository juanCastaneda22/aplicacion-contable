import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { AlertController, ToastController } from '@ionic/angular/standalone';
import { BehaviorSubject } from 'rxjs';
import { vi } from 'vitest';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { TransactionsPage } from './transactions.page';

describe('TransactionsPage', () => {
  let webBridge: FinanceBridgeWeb;
  let lastAlertButtons: Array<{ text: string; role?: string; handler?: () => void }> = [];
  let lastToastOpts: { message: string; buttons?: Array<{ text: string; handler?: () => void }> } | null = null;
  let nextAlertDismissRole: string | undefined;

  beforeEach(async () => {
    webBridge = new FinanceBridgeWeb();
    lastAlertButtons = [];
    lastToastOpts = null;
    nextAlertDismissRole = undefined;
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
      create: async (opts: { message: string; buttons?: Array<{ text: string; handler?: () => void }> }) => {
        lastToastOpts = opts;
        return { present: async () => {} };
      },
    };
    await TestBed.configureTestingModule({
      imports: [TransactionsPage],
      providers: [
        provideRouter([]),
        { provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge },
        { provide: AlertController, useValue: mockAlertCtrl },
        { provide: ToastController, useValue: mockToastCtrl },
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
    await vi.waitFor(() => {
      expect(lastToastOpts?.buttons?.some((b) => b.text === 'Deshacer')).toBe(true);
    });
  });

  it('filters category options by formType, guards dirty edits, and restores detail on cancel', async () => {
    const acc = await webBridge.createAccount({
      bankCode: 'NU',
      name: 'Nu',
      type: 'SAVINGS',
      initialBalanceMinor: 100_000,
      cutoffDate: 0,
    });
    const tx = await webBridge.createTransaction({
      accountId: acc.id,
      direction: 'DEBIT',
      type: 'EXPENSE',
      amountMinor: 500_000,
      description: 'Café',
      transactionAt: Date.now(),
    });

    const fixture = TestBed.createComponent(TransactionsPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();

    component.formType = 'INCOME';
    const incomeOpts = component
      .categoryPickerOptions()
      .filter((o) => o.value !== '' && o.value !== '__CREATE_CATEGORY__');
    expect(incomeOpts.length).toBe(6);

    component.openDetail(tx);
    component.editFromDetail(tx);
    expect(component.detailTx()).toBeNull();
    expect(component.modalOpen()).toBe(true);

    component.formDescription = 'Editado';
    nextAlertDismissRole = 'cancel';
    expect(await component.canDismissModal()).toBe(false);

    component.onCreateEditDismissed();
    expect(component.detailTx()?.id).toBe(tx.id);
  });

  it('applies initial queryParam filters and counts active advanced filters', async () => {
    const acc = await webBridge.createAccount({
      bankCode: 'NU',
      name: 'Nu',
      type: 'SAVINGS',
      initialBalanceMinor: 100_000,
      cutoffDate: 0,
    });
    const initialMap = convertToParamMap({ accountId: acc.id, type: 'EXPENSE', resetFilters: '1' });
    const paramSubject = new BehaviorSubject(initialMap);
    TestBed.overrideProvider(ActivatedRoute, {
      useValue: {
        snapshot: { queryParamMap: initialMap },
        queryParamMap: paramSubject.asObservable(),
      },
    });

    const fixture = TestBed.createComponent(TransactionsPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();

    expect(component.filterAccountId).toBe(acc.id);
    expect(component.filterType).toBe('EXPENSE');
    expect(component.activeAdvancedFilters()).toBe(1);
  });

  it('searches by reference and applies annual date/includeArchived query params', async () => {
    const acc = await webBridge.createAccount({
      bankCode: 'NEQUI',
      name: 'Nequi Archivada',
      type: 'DEPOSIT',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });
    await webBridge.createTransaction({
      accountId: acc.id,
      direction: 'CREDIT',
      type: 'INCOME',
      amountMinor: 15_000_000,
      description: 'Pago cliente',
      reference: 'M98765432',
      transactionAt: Date.parse('2026-06-10T15:00:00.000Z'),
    });
    await webBridge.archiveAccount({ id: acc.id, archived: true });

    const initialMap = convertToParamMap({
      type: 'INCOME',
      fromDate: '2026-01-01',
      toDate: '2026-12-31',
      includeArchived: '1',
      resetFilters: '1',
    });
    const paramSubject = new BehaviorSubject(initialMap);
    TestBed.overrideProvider(ActivatedRoute, {
      useValue: {
        snapshot: { queryParamMap: initialMap },
        queryParamMap: paramSubject.asObservable(),
      },
    });

    const fixture = TestBed.createComponent(TransactionsPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();

    expect(component.filterIncludeArchived).toBe(true);
    expect(component.transactions()).toHaveLength(1);

    await component.onSearch('m9876');
    expect(component.transactions()).toHaveLength(1);
  });

  it('paginates incrementally in batches of 100 and applies credit card drill-down query params', async () => {
    const card = await webBridge.createAccount({
      bankCode: 'NU',
      name: 'Tarjeta Nu',
      type: 'CREDIT_CARD',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });
    const savings = await webBridge.createAccount({
      bankCode: 'NU',
      name: 'Cuenta Nu',
      type: 'SAVINGS',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });
    const baseTime = Date.parse('2026-05-01T15:00:00.000Z');
    for (let i = 0; i < 105; i++) {
      await webBridge.createTransaction({
        accountId: card.id,
        direction: 'DEBIT',
        type: 'EXPENSE',
        amountMinor: 100_000,
        description: `Compra TC ${i}`,
        transactionAt: baseTime + i * 60_000,
      });
    }
    await webBridge.createTransaction({
      accountId: card.id,
      direction: 'CREDIT',
      type: 'TRANSFER',
      amountMinor: 500_000,
      description: 'Abono tarjeta',
      transactionAt: baseTime + 200 * 60_000,
    });
    await webBridge.createTransaction({
      accountId: savings.id,
      direction: 'DEBIT',
      type: 'EXPENSE',
      amountMinor: 200_000,
      description: 'Gasto ahorros',
      transactionAt: baseTime + 201 * 60_000,
    });

    const initialMap = convertToParamMap({
      accountType: 'CREDIT_CARD',
      types: 'EXPENSE,REFUND',
      status: 'CONFIRMED',
      fromDate: '2026-01-01',
      toDate: '2026-12-31',
      resetFilters: '1',
    });
    TestBed.overrideProvider(ActivatedRoute, {
      useValue: {
        snapshot: { queryParamMap: initialMap },
        queryParamMap: new BehaviorSubject(initialMap).asObservable(),
      },
    });

    const fixture = TestBed.createComponent(TransactionsPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();

    expect(component.filterAccountType).toBe('CREDIT_CARD');
    expect(component.filterTypes).toEqual(['EXPENSE', 'REFUND']);
    expect(component.hasMorePages()).toBe(true);
    expect(component.transactions().length).toBe(98);

    const completeMock = vi.fn();
    await component.loadNextPage({ target: { complete: completeMock } } as unknown as CustomEvent);
    expect(completeMock).toHaveBeenCalledTimes(1);
    expect(component.transactions().length).toBe(105);
    expect(component.hasMorePages()).toBe(false);
  });
});
