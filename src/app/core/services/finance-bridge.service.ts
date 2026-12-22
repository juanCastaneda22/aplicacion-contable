import { Injectable, InjectionToken, inject, signal } from '@angular/core';
import { Subject } from 'rxjs';
import {
  BankCode,
  BankIntegrationStatus,
  IntegrationStatus,
  NotificationAccessStatus,
} from '../models/finance.models';
import { FinanceBridge, FinanceBridgePlugin } from '../plugins/finance-bridge.plugin';

export const FINANCE_BRIDGE_TOKEN = new InjectionToken<FinanceBridgePlugin>('FINANCE_BRIDGE_TOKEN', {
  providedIn: 'root',
  factory: () => FinanceBridge,
});

@Injectable({ providedIn: 'root' })
export class FinanceBridgeService {
  private readonly bridge = inject(FINANCE_BRIDGE_TOKEN);
  private readonly transactionsChangedSubject = new Subject<void>();
  private listenerInitialized = false;

  readonly accessStatus = signal<NotificationAccessStatus>({ granted: false, connected: false });
  readonly integrationStatus = signal<IntegrationStatus>({ banks: [] });
  readonly loading = signal<boolean>(false);
  readonly permissionWarning = signal<boolean>(false);
  readonly transactionsChanged$ = this.transactionsChangedSubject.asObservable();

  async initialize(): Promise<void> {
    if (!this.listenerInitialized) {
      this.listenerInitialized = true;
      await this.bridge.addListener('transactionsChanged', () => {
        this.transactionsChangedSubject.next();
      });
    }
    await this.refreshStatus();
  }

  async refreshStatus(): Promise<void> {
    this.loading.set(true);
    try {
      const [access, integrations] = await Promise.all([
        this.bridge.getNotificationAccessStatus(),
        this.bridge.getIntegrationStatus(),
      ]);
      const previouslyGranted = this.accessStatus().granted;
      this.accessStatus.set(access);
      this.integrationStatus.set(integrations);
      this.permissionWarning.set(previouslyGranted && !access.granted);
    } finally {
      this.loading.set(false);
    }
  }

  async openNotificationSettings(): Promise<void> {
    await this.bridge.openNotificationSettings();
  }

  async toggleBank(bank: BankIntegrationStatus): Promise<void> {
    const current = this.integrationStatus().banks;
    const nextEnabled: BankCode[] = current
      .filter((item) => (item.code === bank.code ? !item.enabled : item.enabled))
      .map((item) => item.code);

    const updated = await this.bridge.setEnabledBanks({ banks: nextEnabled });
    this.integrationStatus.set(updated);
  }
}
