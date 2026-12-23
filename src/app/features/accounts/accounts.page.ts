import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  ActionSheetController,
  AlertController,
  IonBadge,
  IonButton,
  IonButtons,
  IonContent,
  IonHeader,
  IonIcon,
  IonInput,
  IonItem,
  IonLabel,
  IonList,
  IonModal,
  IonNote,
  IonTitle,
  IonToggle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import {
  addOutline,
  archiveOutline,
  closeOutline,
  createOutline,
  ellipsisVerticalOutline,
  refreshOutline,
  walletOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import { Account, AccountType, BankCode } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { EmptyStateComponent } from '../../shared/components/empty-state.component';
import {
  SheetPickerModalComponent,
  SheetPickerOption,
} from '../../shared/components/sheet-picker-modal.component';
import {
  accountTypeLabel,
  bankLabel,
  bankShortCode,
  formatAccountLabel,
  formatBogotaDate,
  formatCopInputMask,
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
    EmptyStateComponent,
    SheetPickerModalComponent,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonButtons,
    IonButton,
    IonIcon,
    IonContent,
    IonList,
    IonItem,
    IonLabel,
    IonBadge,
    IonToggle,
    IonNote,
    IonModal,
    IonInput,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-title>Mis cuentas</ion-title>
        <ion-buttons slot="end">
          <ion-button
            fill="solid"
            color="primary"
            size="small"
            class="new-pill-btn"
            (click)="openCreate()"
            data-testid="add-account-btn"
          >
            <ion-icon slot="start" name="add-outline"></ion-icon>
            Nueva
          </ion-button>
        </ion-buttons>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <div class="page-wrap">
        <div class="controls-row">
          <ion-toggle
            [checked]="showArchived()"
            (ionChange)="onToggleArchived($event.detail.checked)"
          >
            Mostrar archivadas
          </ion-toggle>
        </div>

        @if (accounts().length === 0) {
          <div class="grouped-card">
            <app-empty-state
              icon="wallet-outline"
              title="Aún no tienes cuentas"
              description="Registra tus cuentas bancarias para llevar tus saldos y movimientos."
              actionLabel="Crear primera cuenta"
              (actionClick)="openCreate()"
            ></app-empty-state>
          </div>
        } @else {
          <div class="grouped-card">
            <ion-list lines="full">
              @for (acc of accounts(); track acc.id) {
                <ion-item button [detail]="false" [class.archived]="acc.archived" (click)="openAccountMenu(acc)">
                  <div class="bank-avatar" [attr.data-bank]="acc.bankCode" slot="start">
                    {{ bankShortCode(acc.bankCode) }}
                  </div>
                  <ion-label>
                    <h2 class="acc-title-row">
                      <span>{{ acc.name }}</span>
                      @if (acc.archived) {
                        <ion-badge color="medium">Archivada</ion-badge>
                      }
                    </h2>
                    <p>
                      {{ formatAccountLabel(acc.name, acc.bankCode) === acc.name ? accountTypeLabel(acc.type) : bankLabel(acc.bankCode) + ' · ' + accountTypeLabel(acc.type) }}
                    </p>
                    <ion-note>Corte: {{ formatBogotaDate(acc.cutoffDate) }}</ion-note>
                  </ion-label>
                  <div slot="end" class="balance-col">
                    <strong class="tabular-nums" [class.debt]="acc.type === 'CREDIT_CARD'">
                      {{ formatCopMinor(acc.currentBalanceMinor) }}
                    </strong>
                    @if (acc.type === 'CREDIT_CARD') {
                      <small class="debt">Deuda</small>
                    }
                  </div>
                  <ion-button
                    slot="end"
                    fill="clear"
                    size="small"
                    class="more-btn"
                    (click)="$event.stopPropagation(); openAccountMenu(acc)"
                    aria-label="Opciones de cuenta"
                  >
                    <ion-icon slot="icon-only" name="ellipsis-vertical-outline"></ion-icon>
                  </ion-button>
                </ion-item>
              }
            </ion-list>
          </div>
        }
      </div>

      <ion-modal [isOpen]="modalOpen()" (didDismiss)="modalOpen.set(false)">
        <ng-template>
          <ion-header>
            <ion-toolbar>
              <ion-title>{{ editingId() ? 'Editar cuenta' : 'Nueva cuenta' }}</ion-title>
              <ion-buttons slot="end">
                <ion-button fill="clear" (click)="modalOpen.set(false)" aria-label="Cerrar">
                  <ion-icon slot="icon-only" name="close-outline"></ion-icon>
                </ion-button>
              </ion-buttons>
            </ion-toolbar>
          </ion-header>
          <ion-content class="ion-padding">
            <div class="grouped-card">
              <ion-list lines="full">
                <ion-item button [detail]="true" (click)="bankPickerOpen.set(true)">
                  <div class="bank-avatar sm" [attr.data-bank]="formBank" slot="start">
                    {{ bankShortCode(formBank) }}
                  </div>
                  <ion-label>
                    <p>Banco</p>
                    <h3>{{ bankLabel(formBank) }}</h3>
                  </ion-label>
                </ion-item>
                <ion-item button [detail]="true" (click)="typePickerOpen.set(true)">
                  <ion-label>
                    <p>Tipo de producto</p>
                    <h3>{{ accountTypeLabel(formType) }}</h3>
                  </ion-label>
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
                  <span slot="start" class="currency-prefix">$</span>
                  <ion-input
                    label="Saldo inicial (COP)"
                    labelPlacement="stacked"
                    type="text"
                    inputmode="numeric"
                    class="tabular-nums"
                    placeholder="0"
                    [ngModel]="formInitialBalance"
                    (ngModelChange)="onBalanceInput($event)"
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
              </ion-list>
            </div>
            @if (formError()) {
              <p class="error-text">{{ formError() }}</p>
            }
            <ion-button expand="block" class="ion-margin-top" (click)="saveAccount()">
              Guardar cuenta
            </ion-button>
          </ion-content>
        </ng-template>
      </ion-modal>

      <app-sheet-picker-modal
        [isOpen]="bankPickerOpen()"
        title="Seleccionar banco"
        [options]="bankOptions"
        [selectedValue]="formBank"
        (selected)="onBankPicked($event)"
        (dismissed)="bankPickerOpen.set(false)"
      ></app-sheet-picker-modal>

      <app-sheet-picker-modal
        [isOpen]="typePickerOpen()"
        title="Tipo de producto"
        [options]="typeOptions"
        [selectedValue]="formType"
        (selected)="onTypePicked($event)"
        (dismissed)="typePickerOpen.set(false)"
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
      .new-pill-btn {
        --border-radius: 999px;
        min-height: 34px;
        font-size: 13px;
      }
      .controls-row {
        display: flex;
        justify-content: flex-end;
        margin-bottom: 12px;
      }
      .archived {
        opacity: 0.65;
      }
      .acc-title-row {
        display: flex;
        align-items: center;
        gap: 6px;
      }
      .balance-col {
        text-align: right;
        display: flex;
        flex-direction: column;
        align-items: flex-end;
      }
      .balance-col strong {
        font-size: 15px;
        font-weight: 700;
        color: var(--ion-text-color);
      }
      .debt {
        color: var(--app-expense) !important;
      }
      .balance-col small {
        font-size: 11px;
        font-weight: 500;
      }
      .more-btn {
        margin-inline-start: 0;
        --padding-start: 4px;
        --padding-end: 0;
        color: var(--app-text-secondary);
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
        margin: 12px 4px 0;
        font-size: 13px;
      }
    `,
  ],
})
export class AccountsPage implements OnInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private readonly alertCtrl = inject(AlertController);
  private readonly actionSheetCtrl = inject(ActionSheetController);
  private sub?: Subscription;

  readonly accounts = signal<Account[]>([]);
  readonly showArchived = signal(false);
  readonly modalOpen = signal(false);
  readonly editingId = signal<string | null>(null);
  readonly formError = signal<string | null>(null);
  readonly bankPickerOpen = signal(false);
  readonly typePickerOpen = signal(false);

  formBank: BankCode = 'NEQUI';
  formType: AccountType = 'DEPOSIT';
  formName = '';
  formInitialBalance = '0';
  formCutoffDate = toDateInputValue(Date.now());

  readonly bankOptions: SheetPickerOption[] = [
    { value: 'NEQUI', label: 'Nequi', badgeText: 'N', color: '#db2777' },
    { value: 'NU', label: 'Nu', badgeText: 'nu', color: '#7c3aed' },
    { value: 'CAJA_SOCIAL', label: 'Banco Caja Social', badgeText: 'BCS', color: '#1d4ed8' },
  ];

  readonly typeOptions: SheetPickerOption[] = [
    { value: 'SAVINGS', label: 'Cuenta de ahorros' },
    { value: 'DEPOSIT', label: 'Depósito personal' },
    { value: 'CREDIT_CARD', label: 'Tarjeta de crédito' },
  ];

  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDate = formatBogotaDate;
  readonly bankLabel = bankLabel;
  readonly formatAccountLabel = formatAccountLabel;
  readonly accountTypeLabel = accountTypeLabel;
  readonly bankShortCode = bankShortCode;

  constructor() {
    addIcons({
      addOutline,
      createOutline,
      archiveOutline,
      refreshOutline,
      ellipsisVerticalOutline,
      closeOutline,
      walletOutline,
    });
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

  onBankPicked(val: string): void {
    this.formBank = val as BankCode;
  }

  onTypePicked(val: string): void {
    this.formType = val as AccountType;
  }

  onBalanceInput(value: string): void {
    this.formInitialBalance = formatCopInputMask(value ?? '');
  }

  async openAccountMenu(acc: Account): Promise<void> {
    const sheet = await this.actionSheetCtrl.create({
      header: acc.name,
      buttons: [
        {
          text: 'Editar cuenta',
          icon: 'create-outline',
          handler: () => this.openEdit(acc),
        },
        {
          text: acc.archived ? 'Restaurar cuenta' : 'Archivar cuenta',
          icon: acc.archived ? 'refresh-outline' : 'archive-outline',
          role: acc.archived ? undefined : 'destructive',
          handler: () => void this.onToggleArchive(acc),
        },
        { text: 'Cancelar', role: 'cancel' },
      ],
    });
    await sheet.present();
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
    this.formInitialBalance = formatCopInputMask(String(acc.initialBalanceMinor / 100).replace('.', ','));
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
    if (!acc.archived) {
      const alert = await this.alertCtrl.create({
        header: 'Archivar cuenta',
        message: `¿Deseas archivar "${acc.name}"? Su historial se conservará.`,
        buttons: [
          { text: 'Cancelar', role: 'cancel' },
          {
            text: 'Archivar',
            role: 'destructive',
            handler: () => {
              void this.performToggleArchive(acc);
            },
          },
        ],
      });
      await alert.present();
      return;
    }
    await this.performToggleArchive(acc);
  }

  private async performToggleArchive(acc: Account): Promise<void> {
    await this.bridge.archiveAccount(acc.id, !acc.archived);
    await this.loadAccounts();
  }
}
