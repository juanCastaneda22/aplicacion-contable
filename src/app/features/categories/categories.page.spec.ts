import { TestBed } from '@angular/core/testing';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { CategoriesPage } from './categories.page';

describe('CategoriesPage', () => {
  let webBridge: FinanceBridgeWeb;

  beforeEach(async () => {
    webBridge = new FinanceBridgeWeb();
    await TestBed.configureTestingModule({
      imports: [CategoriesPage],
      providers: [{ provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge }],
    }).compileComponents();
  });

  it('shows seeded expense and income categories and supports creating custom ones', async () => {
    const fixture = TestBed.createComponent(CategoriesPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();

    expect(component.categories()).toHaveLength(10); // 10 seeded expense categories

    await component.onTypeChange('INCOME');
    expect(component.categories()).toHaveLength(6); // 6 seeded income categories

    await component.onTypeChange('EXPENSE');
    component.openCreate();
    component.formName = 'Mascotas';
    component.formIcon = 'paw-outline';
    component.formColor = '#15803d';
    await component.saveCategory();

    expect(component.categories()).toHaveLength(11);
    expect(component.categories().some((c) => c.name === 'Mascotas')).toBe(true);
  });
});
