import { TestBed } from '@angular/core/testing';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { AccountsPage } from './accounts.page';

describe('AccountsPage', () => {
  let webBridge: FinanceBridgeWeb;

  beforeEach(async () => {
    webBridge = new FinanceBridgeWeb();
    await TestBed.configureTestingModule({
      imports: [AccountsPage],
      providers: [{ provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge }],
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
    expect(component.accounts()).toHaveLength(0);

    await component.onToggleArchived(true);
    expect(component.accounts()).toHaveLength(1);
    expect(component.accounts()[0].archived).toBe(true);
  });
});
