import { TestBed } from '@angular/core/testing';
import { AlertController, ToastController } from '@ionic/angular/standalone';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { CategoriesPage } from './categories.page';

describe('CategoriesPage', () => {
  let webBridge: FinanceBridgeWeb;
  let lastAlertButtons: Array<{ text: string; role?: string; handler?: () => void }> = [];

  beforeEach(async () => {
    webBridge = new FinanceBridgeWeb();
    lastAlertButtons = [];
    const mockAlertCtrl = {
      create: async (opts: { buttons: Array<{ text: string; role?: string; handler?: () => void }> }) => {
        lastAlertButtons = opts.buttons;
        return { present: async () => {}, onDidDismiss: async () => ({ role: 'destructive' }) };
      },
    };
    const mockToastCtrl = {
      create: async () => ({ present: async () => {} }),
    };
    await TestBed.configureTestingModule({
      imports: [CategoriesPage],
      providers: [
        { provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge },
        { provide: AlertController, useValue: mockAlertCtrl },
        { provide: ToastController, useValue: mockToastCtrl },
      ],
    }).compileComponents();
  });

  it('shows seeded expense and income categories, creates and deletes unused custom ones safely', async () => {
    const fixture = TestBed.createComponent(CategoriesPage);
    const component = fixture.componentInstance;
    await component.ngOnInit();

    expect(component.categories()).toHaveLength(11); // 11 seeded expense categories (incl. Impuestos / 4x1000)

    await component.onTypeChange('INCOME');
    expect(component.categories()).toHaveLength(6); // 6 seeded income categories

    await component.onTypeChange('EXPENSE');
    component.openCreate();
    component.formName = 'Mascotas';
    component.formIcon = 'paw-outline';
    component.formColor = '#15803d';
    await component.saveCategory();

    expect(component.categories()).toHaveLength(12);
    const created = component.categories().find((c) => c.name === 'Mascotas')!;
    expect(created).toBeDefined();

    component.openEdit(created);
    await component.confirmDeleteCategory();
    const deleteBtn = lastAlertButtons.find((b) => b.text === 'Eliminar');
    expect(deleteBtn).toBeDefined();
    deleteBtn?.handler?.();
    await fixture.whenStable();
    await component.loadCategories();
    expect(component.categories()).toHaveLength(11);
  });
});
