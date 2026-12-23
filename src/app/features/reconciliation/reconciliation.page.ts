import { CommonModule } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  IonBackButton,
  IonButton,
  IonButtons,
  IonCard,
  IonCardContent,
  IonCardHeader,
  IonCardTitle,
  IonCheckbox,
  IonContent,
  IonHeader,
  IonInput,
  IonItem,
  IonLabel,
  IonList,
  IonNote,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import { checkmarkDoneOutline } from 'ionicons/icons';
import {
  Account,
  ReconciliationPreview,
  ReconciliationRecord,
} from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { EmptyStateComponent } from '../../shared/components/empty-state.component';
import {
  SheetPickerModalComponent,
  SheetPickerOption,
} from '../../shared/components/sheet-picker-modal.component';
import {
  bankShortCode,
  formatAccountLabel,
  formatBogotaDateTime,
  formatCopInputMask,
  formatCopMinor,
  parseCopToMinor,
} from '../../shared/utils/format.utils';

@Component({
  selector: 'app-reconciliation',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    EmptyStateComponent,
    SheetPickerModalComponent,
    IonHeader,
    IonToolbar,
    IonButtons,
    IonBackButton,
    IonTitle,
    IonContent,
    IonCard,
    IonCardHeader,
    IonCardTitle,
    IonCardContent,
    IonList,
    IonItem,
    IonLabel,
    IonInput,
    IonCheckbox,
    IonButton,
    IonNote,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-buttons slot="start">
          <ion-back-button defaultHref="/tabs/settings"></ion-back-button>
        </ion-buttons>
        <ion-title>Conciliación bancaria</ion-title>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <div class="page-wrap">
        <div class="grouped-card">
          <ion-list lines="full">
            <ion-item button [detail]="true" (click)="accountPickerOpen.set(true)">
              <ion-label>
                <p>Cuenta</p>
                <h3>{{ selectedAccountLabel() }}</h3>
                @if (selectedAccount(); as acc) {
                  <ion-note class="tabular-nums">
                    Saldo registrado actual: {{ formatCopMinor(acc.currentBalanceMinor) }}
                  </ion-note>
                }
              </ion-label>
            </ion-item>
            <ion-item>
              <span slot="start" class="currency-prefix">$</span>
              <ion-input
                label="Saldo real consultado en el banco (COP)"
                labelPlacement="stacked"
                type="text"
                inputmode="numeric"
                class="tabular-nums"
                placeholder="0"
                [ngModel]="realBalanceInput"
                (ngModelChange)="onBalanceInput($event)"
              ></ion-input>
            </ion-item>
          </ion-list>
        </div>

        <ion-button expand="block" (click)="calculatePreview()">
          Calcular diferencia
        </ion-button>
        @if (formError()) {
          <p class="error-text">{{ formError() }}</p>
        }

        @if (preview(); as p) {
          <ion-card class="ion-margin-top">
            <ion-card-header>
              <ion-card-title>{{ p.accountName }}</ion-card-title>
            </ion-card-header>
            <ion-card-content>
              <p class="tabular-nums">Saldo calculado: <strong>{{ formatCopMinor(p.calculatedBalanceMinor) }}</strong></p>
              <p class="tabular-nums">Saldo real: <strong>{{ formatCopMinor(p.realBalanceMinor) }}</strong></p>
              <p class="tabular-nums">Diferencia: <strong>{{ formatCopMinor(p.differenceMinor) }}</strong></p>
              @if (p.pendingTransactionsCount > 0) {
                <ion-note color="warning">
                  Existen {{ p.pendingTransactionsCount }} movimiento(s) pendiente(s) de revisión.
                </ion-note>
              }
              @if (p.differenceMinor !== 0) {
                <ion-item lines="none">
                  <ion-checkbox [(ngModel)]="applyAdjustment" labelPlacement="end">
                    Crear ajuste de conciliación (no cuenta como ingreso ni gasto)
                  </ion-checkbox>
                </ion-item>
                <ion-item>
                  <ion-input
                    label="Justificación del ajuste"
                    labelPlacement="stacked"
                    placeholder="Ej. Comisión no notificada"
                    [(ngModel)]="notes"
                  ></ion-input>
                </ion-item>
              }
              <ion-button expand="block" class="ion-margin-top" (click)="confirmReconciliation()">
                Confirmar conciliación
              </ion-button>
            </ion-card-content>
          </ion-card>
        }

        <div class="section-label">Historial</div>
        <div class="grouped-card">
          @if (history().length === 0) {
            <app-empty-state
              icon="checkmark-done-outline"
              title="Sin conciliaciones aún"
              description="Compara el saldo de tus cuentas con el banco para registrar ajustes."
            ></app-empty-state>
          } @else {
            <ion-list lines="full">
              @for (r of history(); track r.id) {
                <ion-item>
                  <ion-label>
                    <h3>{{ r.accountName || r.accountId }}</h3>
                    <p class="tabular-nums">Diferencia: {{ formatCopMinor(r.differenceMinor) }}</p>
                    <ion-note>{{ formatBogotaDateTime(r.reconciledAt) }}</ion-note>
                  </ion-label>
                </ion-item>
              }
            </ion-list>
          }
        </div>
      </div>

      <app-sheet-picker-modal
        [isOpen]="accountPickerOpen()"
        title="Seleccionar cuenta"
        [options]="accountOptions()"
        [selectedValue]="selectedAccountId"
        (selected)="onAccountPicked($event)"
        (dismissed)="accountPickerOpen.set(false)"
      ></app-sheet-picker-modal>
    </ion-content>
  `,
  styles: [
    `
      .page-wrap {
        max-width: 600px;
        margin: 0 auto;
        padding-bottom: 24px;
      }
      .currency-prefix {
        font-size: 16px;
        font-weight: 700;
        color: var(--app-text-secondary);
        margin-top: 16px;
        margin-right: 4px;
      }
      .error-text {
        color: var(--app-expense);
        margin: 8px 4px 0;
        font-size: 13px;
      }
      .section-label {
        font-size: 12px;
        font-weight: 700;
        color: var(--app-text-secondary);
        margin: 20px 4px 6px;
        text-transform: uppercase;
        letter-spacing: 0.03em;
      }
    `,
  ],
})
export class ReconciliationPage implements OnInit {
  private readonly bridge = inject(FinanceBridgeService);

  readonly accounts = signal<Account[]>([]);
  readonly preview = signal<ReconciliationPreview | null>(null);
  readonly history = signal<ReconciliationRecord[]>([]);
  readonly formError = signal<string | null>(null);
  readonly accountPickerOpen = signal(false);

  selectedAccountId = '';
  realBalanceInput = '';
  applyAdjustment = false;
  notes = '';

  readonly accountOptions = computed<SheetPickerOption[]>(() =>
    this.accounts().map((a) => ({
      value: a.id,
      label: formatAccountLabel(a.name, a.bankCode),
      subtitle: formatCopMinor(a.currentBalanceMinor),
      badgeText: bankShortCode(a.bankCode),
      color: a.bankCode === 'NEQUI' ? '#db2777' : a.bankCode === 'NU' ? '#7c3aed' : '#1d4ed8',
    })),
  );

  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDateTime = formatBogotaDateTime;

  constructor() {
    addIcons({ checkmarkDoneOutline });
  }

  async ngOnInit(): Promise<void> {
    await this.bridge.initialize();
    const [accounts, history] = await Promise.all([
      this.bridge.getAccounts(false),
      this.bridge.getReconciliations(),
    ]);
    this.accounts.set(accounts);
    this.selectedAccountId = accounts.length === 1 ? accounts[0].id : '';
    this.history.set(history);
  }

  selectedAccount(): Account | undefined {
    return this.accounts().find((a) => a.id === this.selectedAccountId);
  }

  selectedAccountLabel(): string {
    const acc = this.selectedAccount();
    return acc ? formatAccountLabel(acc.name, acc.bankCode) : 'Seleccionar cuenta';
  }

  onAccountPicked(id: string): void {
    this.selectedAccountId = id;
    this.invalidatePreview();
  }

  onBalanceInput(value: string): void {
    this.realBalanceInput = formatCopInputMask(value ?? '');
    this.invalidatePreview();
  }

  invalidatePreview(): void {
    this.preview.set(null);
    this.formError.set(null);
  }

  async calculatePreview(): Promise<void> {
    try {
      this.formError.set(null);
      if (!this.selectedAccountId) throw new Error('Selecciona una cuenta primero');
      const realMinor = parseCopToMinor(this.realBalanceInput, true);
      this.preview.set(await this.bridge.previewReconciliation(this.selectedAccountId, realMinor));
    } catch (err) {
      this.preview.set(null);
      this.formError.set(err instanceof Error ? err.message : 'Error calculando conciliación');
    }
  }

  async confirmReconciliation(): Promise<void> {
    const p = this.preview();
    if (!p) return;
    try {
      this.formError.set(null);
      const fresh = await this.bridge.previewReconciliation(p.accountId, p.realBalanceMinor);
      if (fresh.calculatedBalanceMinor !== p.calculatedBalanceMinor) {
        this.preview.set(null);
        this.formError.set('El saldo registrado cambió. Recalcula la diferencia antes de confirmar.');
        return;
      }
      await this.bridge.confirmReconciliation({
        accountId: p.accountId,
        realBalanceMinor: p.realBalanceMinor,
        applyAdjustment: this.applyAdjustment,
        notes: this.notes,
      });
      this.preview.set(null);
      this.notes = '';
      this.applyAdjustment = false;
      this.history.set(await this.bridge.getReconciliations());
    } catch (err) {
      this.formError.set(err instanceof Error ? err.message : 'Error confirmando conciliación');
    }
  }
}
