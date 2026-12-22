import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  IonBadge,
  IonButton,
  IonButtons,
  IonCard,
  IonCardContent,
  IonContent,
  IonHeader,
  IonIcon,
  IonInput,
  IonItem,
  IonLabel,
  IonList,
  IonModal,
  IonNote,
  IonSelect,
  IonSelectOption,
  IonTitle,
  IonToggle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import { addOutline, archiveOutline, createOutline, refreshOutline } from 'ionicons/icons';
import { Subscription } from 'rxjs';
import { Account, AccountType, BankCode } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import {
  accountTypeLabel,
  bankLabel,
  formatBogotaDate,
  formatCopMinor,
  parseCopToMinor,
  toDateInputValue,
} from '../../shared/utils/format.utils';

@Component({
  selector: 'app-accounts',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonButtons,
    IonButton,
    IonIcon,
    IonContent,
    IonCard,
    IonCardContent,
    IonList,
    IonItem,
    IonLabel,
    IonBadge,
    IonToggle,
    IonNote,
    IonModal,
    IonInput,
    IonSelect,
    IonSelectOption,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-title>Mis cuentas</ion-title>
        <ion-buttons slot="end">
          <ion-button (click)="openCreate()" data-testid="add-account-btn">
            <ion-icon slot="start" name="add-outline"></ion-icon>
            Nueva
          </ion-button>
        </ion-buttons>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <div class="controls-row">
        <ion-toggle
          [checked]="showArchived()"
          (ionChange)="onToggleArchived($event.detail.checked)"
        >
          Mostrar archivadas
        </ion-toggle>
      </div>

      @if (accounts().length === 0) {
        <ion-card>
          <ion-card-content class="empty-state">
            <p>Aún no has registrado cuentas bancarias.</p>
            <ion-button (click)="openCreate()">Crear primera cuenta</ion-button>
          </ion-card-content>
        </ion-card>
      } @else {
        <ion-list lines="full" class="accounts-list">
          @for (acc of accounts(); track acc.id) {
            <ion-item [class.archived]="acc.archived">
              <div class="bank-badge" [attr.data-bank]="acc.bankCode" slot="start">
                {{ bankShort(acc.bankCode) }}
              </div>
              <ion-label>
                <h2>
                  {{ acc.name }}
                  @if (acc.archived) {
                    <ion-badge color="medium">Archivada</ion-badge>
                  }
                </h2>
                <p>{{ bankLabel(acc.bankCode) }} · {{ accountTypeLabel(acc.type) }}</p>
                <ion-note>Corte: {{ formatBogotaDate(acc.cutoffDate) }}</ion-note>
              </ion-label>
              <div slot="end" class="balance-col">
                <strong [class.debt]="acc.type === 'CREDIT_CARD'">
                  {{ formatCopMinor(acc.currentBalanceMinor) }}
                </strong>
                <small>
                  {{ acc.type === 'CREDIT_CARD' ? 'Saldo de deuda registrado' : 'Saldo registrado' }}
                </small>
                <div class="row-actions">
                  <ion-button fill="clear" size="small" (click)="openEdit(acc)">
                    <ion-icon slot="icon-only" name="create-outline"></ion-icon>
                  </ion-button>
                  <ion-button fill="clear" size="small" color="medium" (click)="onToggleArchive(acc)">
                    <ion-icon
                      slot="icon-only"
                      [name]="acc.archived ? 'refresh-outline' : 'archive-outline'"
                    ></ion-icon>
                  </ion-button>
                </div>
              </div>
            </ion-item>
          }
        </ion-list>
      }

      <ion-modal [isOpen]="modalOpen()" (didDismiss)="modalOpen.set(false)">
        <ng-template>
          <ion-header>
            <ion-toolbar>
              <ion-title>{{ editingId() ? 'Editar cuenta' : 'Nueva cuenta' }}</ion-title>
              <ion-buttons slot="end">
                <ion-button (click)="modalOpen.set(false)">Cerrar</ion-button>
              </ion-buttons>
            </ion-toolbar>
          </ion-header>
          <ion-content class="ion-padding">
            <ion-item>
              <ion-select label="Banco" labelPlacement="stacked" [(ngModel)]="formBank">
                <ion-select-option value="NEQUI">Nequi</ion-select-option>
                <ion-select-option value="NU">Nu</ion-select-option>
                <ion-select-option value="CAJA_SOCIAL">Banco Caja Social</ion-select-option>
              </ion-select>
            </ion-item>
            <ion-item>
              <ion-select label="Tipo de producto" labelPlacement="stacked" [(ngModel)]="formType">
                <ion-select-option value="SAVINGS">Cuenta de ahorros</ion-select-option>
                <ion-select-option value="DEPOSIT">Depósito personal</ion-select-option>
                <ion-select-option value="CREDIT_CARD">Tarjeta de crédito</ion-select-option>
              </ion-select>
            </ion-item>
            <ion-item>
              <ion-input
                label="Nombre de la cuenta"
                labelPlacement="stacked"
                placeholder="Ej. Cuenta Nu"
                [(ngModel)]="formName"
              ></ion-input>
            </ion-item>
            <ion-item>
              <ion-input
                label="Saldo inicial (COP)"
                labelPlacement="stacked"
                type="text"
                placeholder="Ej. 850000"
                [(ngModel)]="formInitialBalance"
              ></ion-input>
            </ion-item>
            <ion-item>
              <ion-input
                label="Fecha de corte"
                labelPlacement="stacked"
                type="date"
                [(ngModel)]="formCutoffDate"
              ></ion-input>
            </ion-item>
            @if (formError()) {
              <p class="error-text">{{ formError() }}</p>
            }
            <ion-button expand="block" class="ion-margin-top" (click)="saveAccount()">
              Guardar cuenta
            </ion-button>
          </ion-content>
        </ng-template>
      </ion-modal>
    </ion-content>
  `,
  styles: [
    `
      .controls-row {
        display: flex;
        justify-content: flex-end;
        margin-bottom: 12px;
      }
      .accounts-list {
        border-radius: 12px;
        overflow: hidden;
      }
      .archived {
        opacity: 0.65;
      }
      .bank-badge {
        width: 40px;
        height: 40px;
        border-radius: 10px;
        display: flex;
        align-items: center;
        justify-content: center;
        font-weight: 700;
        font-size: 0.8rem;
        color: #fff;
        background: var(--ion-color-primary);
      }
      .bank-badge[data-bank='NEQUI'] {
        background: #db2777;
      }
      .bank-badge[data-bank='NU'] {
        background: #7c3aed;
      }
      .bank-badge[data-bank='CAJA_SOCIAL'] {
        background: #1d4ed8;
      }
      .balance-col {
        text-align: right;
        display: flex;
        flex-direction: column;
        align-items: flex-end;
      }
      .balance-col strong {
        font-size: 0.95rem;
      }
      .balance-col strong.debt {
        color: var(--ion-color-danger);
      }
      .balance-col small {
        font-size: 0.7rem;
        color: var(--ion-color-medium);
      }
      .row-actions {
        display: flex;
        gap: 2px;
      }
      .empty-state {
        text-align: center;
      }
      .error-text {
        color: var(--ion-color-danger);
        margin: 12px 4px 0;
        font-size: 0.9rem;
      }
    `,
  ],
})
export class AccountsPage implements OnInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private sub?: Subscription;

  readonly accounts = signal<Account[]>([]);
  readonly showArchived = signal(false);
  readonly modalOpen = signal(false);
  readonly editingId = signal<string | null>(null);
  readonly formError = signal<string | null>(null);

  formBank: BankCode = 'NEQUI';
  formType: AccountType = 'DEPOSIT';
  formName = '';
  formInitialBalance = '0';
  formCutoffDate = toDateInputValue(Date.now());

  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDate = formatBogotaDate;
  readonly bankLabel = bankLabel;
  readonly accountTypeLabel = accountTypeLabel;

  constructor() {
    addIcons({ addOutline, createOutline, archiveOutline, refreshOutline });
  }

  async ngOnInit(): Promise<void> {
    await this.bridge.initialize();
    this.sub = this.bridge.transactionsChanged$.subscribe(() => void this.loadAccounts());
    await this.loadAccounts();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  async loadAccounts(): Promise<void> {
    this.accounts.set(await this.bridge.getAccounts(this.showArchived()));
  }

  async onToggleArchived(checked: boolean): Promise<void> {
    this.showArchived.set(checked);
    await this.loadAccounts();
  }

  openCreate(): void {
    this.editingId.set(null);
    this.formBank = 'NEQUI';
    this.formType = 'DEPOSIT';
    this.formName = '';
    this.formInitialBalance = '0';
    this.formCutoffDate = toDateInputValue(Date.now());
    this.formError.set(null);
    this.modalOpen.set(true);
  }

  openEdit(acc: Account): void {
    this.editingId.set(acc.id);
    this.formBank = acc.bankCode;
    this.formType = acc.type;
    this.formName = acc.name;
    this.formInitialBalance = String(acc.initialBalanceMinor / 100);
    this.formCutoffDate = toDateInputValue(acc.cutoffDate);
    this.formError.set(null);
    this.modalOpen.set(true);
  }

  async saveAccount(): Promise<void> {
    try {
      this.formError.set(null);
      if (!this.formName.trim()) {
        throw new Error('Ingresa un nombre para la cuenta');
      }
      const initialBalanceMinor = parseCopToMinor(this.formInitialBalance, true);
      const cutoffDate = Date.parse(`${this.formCutoffDate}T05:00:00.000Z`);
      if (!Number.isFinite(cutoffDate)) {
        throw new Error('Fecha de corte inválida');
      }

      const id = this.editingId();
      if (id) {
        await this.bridge.updateAccount({
          id,
          bankCode: this.formBank,
          type: this.formType,
          name: this.formName,
          initialBalanceMinor,
          cutoffDate,
        });
      } else {
        await this.bridge.createAccount({
          bankCode: this.formBank,
          type: this.formType,
          name: this.formName,
          initialBalanceMinor,
          cutoffDate,
        });
      }
      this.modalOpen.set(false);
      await this.loadAccounts();
    } catch (err) {
      this.formError.set(err instanceof Error ? err.message : 'Error guardando la cuenta');
    }
  }

  async onToggleArchive(acc: Account): Promise<void> {
    await this.bridge.archiveAccount(acc.id, !acc.archived);
    await this.loadAccounts();
  }

  bankShort(code: BankCode): string {
    switch (code) {
      case 'NEQUI':
        return 'N';
      case 'NU':
        return 'nu';
      case 'CAJA_SOCIAL':
        return 'BCS';
    }
  }
}
