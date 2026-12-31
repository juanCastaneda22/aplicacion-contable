import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import {
  ActionSheetController,
  AlertController,
  IonBadge,
  IonButton,
  IonButtons,
  IonContent,
  IonFab,
  IonFabButton,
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
  ToastController,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import {
  addOutline,
  archiveOutline,
  checkmarkDoneOutline,
  closeOutline,
  createOutline,
  ellipsisVerticalOutline,
  listOutline,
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
  bogotaStartOfDayUtc,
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
    IonFab,
    IonFabButton,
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
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <ion-fab slot="fixed" vertical="bottom" horizontal="end">
        <ion-fab-button
          color="primary"
          (click)="openCreate()"
          aria-label="Crear nueva cuenta"
          data-testid="add-account-btn"
        >
          <ion-icon name="add-outline"></ion-icon>
        </ion-fab-button>
      </ion-fab>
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
            @if (!showArchived() && hasArchivedAccounts()) {
              <app-empty-state
                icon="archive-outline"
                title="Solo tienes cuentas archivadas"
                description="Activa «Mostrar archivadas» para consultarlas o restaurarlas."
                actionLabel="Mostrar archivadas"
                (actionClick)="onToggleArchived(true)"
              ></app-empty-state>
            } @else {
              <app-empty-state
                icon="wallet-outline"
                title="Aún no tienes cuentas"
                description="Registra tus cuentas bancarias para llevar tus saldos y movimientos."
                actionLabel="Crear primera cuenta"
                (actionClick)="openCreate()"
              ></app-empty-state>
            }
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

      <ion-modal [isOpen]="modalOpen()" [canDismiss]="canDismissModal" (didDismiss)="modalOpen.set(false)">
        <ng-template>
          <ion-header>
            <ion-toolbar>
              <ion-title>{{ editingId() ? 'Editar cuenta' : 'Nueva cuenta' }}</ion-title>
              <ion-buttons slot="end">
                <ion-button fill="clear" (click)="requestCloseModal()" aria-label="Cerrar">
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
                    <p>Entidad o medio</p>
                    <h3>{{ bankLabel(formBank) }}</h3>
                  </ion-label>
                </ion-item>
                @if (formBank !== 'CASH') {
                  <ion-item button [detail]="true" (click)="typePickerOpen.set(true)">
                    <ion-label>
                      <p>Tipo de producto</p>
                      <h3>{{ accountTypeLabel(formType) }}</h3>
                    </ion-label>
                  </ion-item>
                }
                <ion-item>
                  <ion-input
                    label="Nombre de la cuenta"
                    labelPlacement="stacked"
                    [placeholder]="formBank === 'CASH' ? 'Ej. Efectivo / Billetera' : 'Ej. Cuenta Nu'"
                    [(ngModel)]="formName"
                  ></ion-input>
                </ion-item>
                <ion-item>
                  <span slot="start" class="currency-prefix">$</span>
                  <ion-input
                    [label]="formType === 'CREDIT_CARD' ? 'Deuda inicial (COP)' : 'Saldo inicial (COP)'"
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
            <p class="field-hint">
              Solo los movimientos confirmados desde la fecha de corte ajustan el saldo registrado de esta cuenta.
            </p>
            @if (formError()) {
              <p class="error-text">{{ formError() }}</p>
            }
            <ion-button expand="block" class="ion-margin-top" [disabled]="saving()" (click)="saveAccount()">
              {{ saving() ? 'Guardando...' : 'Guardar cuenta' }}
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
        padding-bottom: 88px;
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
        flex-wrap: wrap;
      }
      .balance-col {
        text-align: right;
        display: flex;
        flex-direction: column;
        align-items: flex-end;
        max-width: 44%;
      }
      .balance-col strong {
        font-size: 15px;
        font-weight: 700;
        color: var(--ion-text-color);
        overflow-wrap: anywhere;
      }
      .field-hint {
        margin: 6px 6px 0;
        font-size: 12px;
        line-height: 1.4;
        color: var(--app-text-secondary);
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
  private readonly router = inject(Router);
  private readonly alertCtrl = inject(AlertController);
  private readonly actionSheetCtrl = inject(ActionSheetController);
  private readonly toastCtrl = inject(ToastController);
  private sub?: Subscription;
  private initialFormSnapshot = '';

  readonly accounts = signal<Account[]>([]);
  readonly showArchived = signal(false);
  readonly hasArchivedAccounts = signal(false);
  readonly modalOpen = signal(false);
  readonly saving = signal(false);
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
    { value: 'CASH', label: 'Efectivo', subtitle: 'Registro manual de dinero físico', badgeText: '$', color: '#15803d' },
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
      listOutline,
      checkmarkDoneOutline,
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
    const list = await this.bridge.getAccounts(this.showArchived());
    this.accounts.set(list);
    if (!this.showArchived() && list.length === 0) {
      const all = await this.bridge.getAccounts(true);
      this.hasArchivedAccounts.set(all.some((a) => a.archived));
    } else {
      this.hasArchivedAccounts.set(false);
    }
  }

  async onToggleArchived(checked: boolean): Promise<void> {
    this.showArchived.set(checked);
    await this.loadAccounts();
  }

  onBankPicked(val: string): void {
    this.formBank = val as BankCode;
    if (this.formBank === 'CASH') {
      this.formType = 'CASH';
    } else if (this.formType === 'CASH') {
      this.formType = 'DEPOSIT';
    }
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
          text: 'Ver movimientos',
          icon: 'list-outline',
          role: 'movements',
        },
        {
          text: 'Conciliar cuenta',
          icon: 'checkmark-done-outline',
          role: 'reconcile',
        },
        {
          text: 'Editar cuenta',
          icon: 'create-outline',
          role: 'edit',
        },
        {
          text: acc.archived ? 'Restaurar cuenta' : 'Archivar cuenta',
          icon: acc.archived ? 'refresh-outline' : 'archive-outline',
          role: acc.archived ? 'restore' : 'archive',
        },
        { text: 'Cancelar', role: 'cancel' },
      ],
    });
    await sheet.present();
    const { role } = await sheet.onDidDismiss();
    if (role === 'movements') {
      void this.router.navigate(['/tabs/transactions'], {
        queryParams: { accountId: acc.id, resetFilters: '1' },
      });
    } else if (role === 'reconcile') {
      void this.router.navigate(['/reconciliation'], {
        queryParams: { accountId: acc.id, returnTo: '/tabs/accounts' },
      });
    } else if (role === 'edit') {
      this.openEdit(acc);
    } else if (role === 'archive' || role === 'restore') {
      await this.onToggleArchive(acc);
    }
  }

  openCreate(): void {
    this.editingId.set(null);
    this.formBank = 'NEQUI';
    this.formType = 'DEPOSIT';
    this.formName = '';
    this.formInitialBalance = '';
    this.formCutoffDate = toDateInputValue(Date.now());
    this.formError.set(null);
    this.initialFormSnapshot = this.formSnapshot();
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
    this.initialFormSnapshot = this.formSnapshot();
    this.modalOpen.set(true);
  }

  isFormDirty(): boolean {
    return this.formSnapshot() !== this.initialFormSnapshot;
  }

  readonly canDismissModal = async (_data?: unknown, role?: string): Promise<boolean> => {
    if (role === 'saved' || !this.isFormDirty()) return true;
    const alert = await this.alertCtrl.create({
      header: '¿Descartar cambios?',
      message: 'Tienes cambios sin guardar en esta cuenta.',
      buttons: [
        { text: 'Seguir editando', role: 'cancel' },
        { text: 'Descartar', role: 'destructive' },
      ],
    });
    await alert.present();
    const res = await alert.onDidDismiss();
    return res.role === 'destructive';
  };

  async requestCloseModal(): Promise<void> {
    if (await this.canDismissModal()) {
      this.modalOpen.set(false);
    }
  }

  async saveAccount(): Promise<void> {
    if (this.saving()) return;
    try {
      this.saving.set(true);
      this.formError.set(null);
      if (!this.formName.trim()) {
        throw new Error('Ingresa un nombre para la cuenta');
      }
      const initialBalanceMinor =
        this.formInitialBalance.trim() === '' ? 0 : parseCopToMinor(this.formInitialBalance, true);
      const cutoffDate = bogotaStartOfDayUtc(this.formCutoffDate);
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
      this.initialFormSnapshot = this.formSnapshot();
      this.modalOpen.set(false);
      await this.loadAccounts();
      await this.showToast(id ? 'Cuenta actualizada' : 'Cuenta creada');
    } catch (err) {
      this.formError.set(err instanceof Error ? err.message : 'Error guardando la cuenta');
    } finally {
      this.saving.set(false);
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
    const nextArchived = !acc.archived;
    await this.bridge.archiveAccount(acc.id, nextArchived);
    await this.loadAccounts();
    await this.showToast(nextArchived ? 'Cuenta archivada' : 'Cuenta restaurada');
  }

  private formSnapshot(): string {
    return JSON.stringify({
      bank: this.formBank,
      type: this.formType,
      name: this.formName,
      initialBalance: this.formInitialBalance,
      cutoffDate: this.formCutoffDate,
    });
  }

  private async showToast(message: string): Promise<void> {
    const toast = await this.toastCtrl.create({
      message,
      duration: 2400,
      color: 'success',
    });
    await toast.present();
  }
}
