import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { ImportsPage } from './imports.page';

describe('ImportsPage', () => {
  it('previews CSV import and records completed import history', async () => {
    const webBridge = new FinanceBridgeWeb();
    const acc = await webBridge.createAccount({
      bankCode: 'NEQUI',
      name: 'Nequi',
      type: 'DEPOSIT',
      initialBalanceMinor: 0,
      cutoffDate: 0,
    });

    await TestBed.configureTestingModule({
      imports: [ImportsPage],
      providers: [
        provideRouter([]),
        { provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(ImportsPage);
    const comp = fixture.componentInstance;
    await comp.ngOnInit();

    comp.selectedAccountId = acc.id;
    comp.selectedFormat = 'CSV';
    comp.fileName = 'test.csv';
    comp.contentBase64 = btoa('date,description,amount\n2026-12-01,Compra,10000');

    await comp.runPreview();
    expect(comp.preview()?.supported).toBe(true);
    expect(comp.preview()?.totalFound).toBe(1);

    await comp.confirmImport();
    expect(comp.history()).toHaveLength(1);
  });

  it('rejects files exceeding the 5 MB safety limit without crashing', async () => {
    const webBridge = new FinanceBridgeWeb();
    await TestBed.configureTestingModule({
      imports: [ImportsPage],
      providers: [
        provideRouter([]),
        { provide: FINANCE_BRIDGE_TOKEN, useValue: webBridge },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(ImportsPage);
    const comp = fixture.componentInstance;
    await comp.ngOnInit();

    const oversizedFile = {
      name: 'huge.csv',
      size: 6 * 1024 * 1024,
      arrayBuffer: async () => new ArrayBuffer(0),
    } as unknown as File;

    await comp.onFileSelected({
      target: { files: [oversizedFile] },
    } as unknown as Event);

    expect(comp.isErrorMessage()).toBe(true);
    expect(comp.statusMessage()).toContain('5 MB');
    expect(comp.contentBase64).toBe('');
  });
});
