import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { FinanceBridgeWeb } from '../../core/plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN } from '../../core/services/finance-bridge.service';
import { TransfersPage } from './transfers.page';

describe('TransfersPage', () => {
  it('loads suggested transfers and renders empty state cleanly', async () => {
    await TestBed.configureTestingModule({
      imports: [TransfersPage],
      providers: [
        provideRouter([]),
        { provide: FINANCE_BRIDGE_TOKEN, useValue: new FinanceBridgeWeb() },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(TransfersPage);
    await fixture.componentInstance.ngOnInit();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Transferencias propias');
  });
});
