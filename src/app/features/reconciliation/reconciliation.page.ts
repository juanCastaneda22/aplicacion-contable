import { CommonModule } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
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
  IonSelect,
  IonSelectOption,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import {
  Account,
  ReconciliationPreview,
  ReconciliationRecord,
} from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import {
  bankLabel,
  formatBogotaDateTime,
  formatCopMinor,
  parseCopToMinor,
} from '../../shared/utils/format.utils';

@Component({
  selector: 'app-reconciliation',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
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
    IonSelect,
    IonSelectOption,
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
      <ion-card>
        <ion-card-header>
          <ion-card-title>Comparar saldo</ion-card-title>
        </ion-card-header>
        <ion-card-content>
          <ion-item>
            <ion-select label="Cuenta" labelPlacement="stacked" [(ngModel)]="selectedAccountId">
              @for (acc of accounts(); track acc.id) {
                <ion-select-option [value]="acc.id">
                  {{ acc.name }} ({{ bankLabel(acc.bankCode) }})
                </ion-select-option>
              }
            </ion-select>
          </ion-item>
          <ion-item>
            <ion-input
              label="Saldo real consultado en el banco (COP)"
              labelPlacement="stacked"
              type="text"
              placeholder="Ej. 850000"
              [(ngModel)]="realBalanceInput"
            ></ion-input>
          </ion-item>
          <ion-button expand="block" class="ion-margin-top" (click)="calculatePreview()">
            Calcular diferencia
          </ion-button>
          @if (formError()) {
            <p class="error-text">{{ formError() }}</p>
          }
        </ion-card-content>
      </ion-card>

      @if (preview(); as p) {
        <ion-card>
          <ion-card-header>
            <ion-card-title>{{ p.accountName }}</ion-card-title>
          </ion-card-header>
          <ion-card-content>
            <p>Saldo calculado: <strong>{{ formatCopMinor(p.calculatedBalanceMinor) }}</strong></p>
            <p>Saldo real: <strong>{{ formatCopMinor(p.realBalanceMinor) }}</strong></p>
            <p>Diferencia: <strong>{{ formatCopMinor(p.differenceMinor) }}</strong></p>
            @if (p.pendingTransactionsCount > 0) {
              <ion-note color="warning">
                Existen {{ p.pendingTransactionsCount }} movimiento(s) pendiente(s) de revisión.
              </ion-note>
            }
            @if (p.differenceMinor !== 0) {
              <ion-item lines="none">
                <ion-checkbox [(ngModel)]="applyAdjustment" labelPlacement="end">
                  Crear ajuste de conciliación (no se contabiliza como ingreso ni gasto)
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

      <ion-card>
        <ion-card-header>
          <ion-card-title>Historial</ion-card-title>
        </ion-card-header>
        <ion-card-content>
          @if (history().length === 0) {
            <p class="empty">Sin conciliaciones registradas.</p>
          } @else {
            <ion-list lines="full">
              @for (r of history(); track r.id) {
                <ion-item>
                  <ion-label>
                    <h3>{{ r.accountName || r.accountId }}</h3>
                    <p>Diferencia: {{ formatCopMinor(r.differenceMinor) }}</p>
                    <ion-note>{{ formatBogotaDateTime(r.reconciledAt) }}</ion-note>
                  </ion-label>
                </ion-item>
              }
            </ion-list>
          }
        </ion-card-content>
      </ion-card>
    </ion-content>
  `,
  styles: [
    `
      .error-text {
        color: var(--ion-color-danger);
        margin-top: 8px;
      }
      .empty {
        text-align: center;
        color: var(--ion-color-medium);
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

  selectedAccountId = '';
  realBalanceInput = '';
  applyAdjustment = false;
  notes = '';

  readonly bankLabel = bankLabel;
  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDateTime = formatBogotaDateTime;

  async ngOnInit(): Promise<void> {
    await this.bridge.initialize();
    const [accounts, history] = await Promise.all([
      this.bridge.getAccounts(false),
      this.bridge.getReconciliations(),
    ]);
    this.accounts.set(accounts);
    this.selectedAccountId = accounts[0]?.id ?? '';
    this.history.set(history);
  }

  async calculatePreview(): Promise<void> {
    try {
      this.formError.set(null);
      if (!this.selectedAccountId) throw new Error('Selecciona una cuenta primero');
      const realMinor = parseCopToMinor(this.realBalanceInput, true);
      this.preview.set(await this.bridge.previewReconciliation(this.selectedAccountId, realMinor));
    } catch (err) {
      this.formError.set(err instanceof Error ? err.message : 'Error calculando conciliación');
    }
  }

  async confirmReconciliation(): Promise<void> {
    const p = this.preview();
    if (!p) return;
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
  }
}
