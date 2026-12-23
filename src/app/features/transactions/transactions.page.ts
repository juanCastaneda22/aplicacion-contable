import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  IonBadge,
  IonButton,
  IonButtons,
  IonCard,
  IonCardContent,
  IonCheckbox,
  IonChip,
  IonContent,
  IonHeader,
  IonIcon,
  IonInput,
  IonItem,
  IonLabel,
  IonList,
  IonModal,
  IonNote,
  IonSearchbar,
  IonSelect,
  IonSelectOption,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import { addOutline, banOutline, createOutline, funnelOutline } from 'ionicons/icons';
import { Subscription } from 'rxjs';
import {
  Account,
  BankCode,
  Category,
  Transaction,
  TransactionDirection,
  TransactionFilters,
  TransactionStatus,
  TransactionType,
} from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import {
  bankLabel,
  formatBogotaDateTime,
  formatCopMinor,
  parseCopToMinor,
  sourceTypeLabel,
  toDateInputValue,
  transactionStatusLabel,
  transactionTypeLabel,
} from '../../shared/utils/format.utils';

@Component({
  selector: 'app-transactions',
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
    IonSearchbar,
    IonCheckbox,
    IonChip,
    IonCard,
    IonCardContent,
    IonList,
    IonItem,
    IonLabel,
    IonBadge,
    IonNote,
    IonModal,
    IonInput,
    IonSelect,
    IonSelectOption,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-title>Movimientos</ion-title>
        <ion-buttons slot="end">
          <ion-button fill="clear" (click)="filtersOpen.set(!filtersOpen())">
            <ion-icon slot="icon-only" name="funnel-outline"></ion-icon>
          </ion-button>
          <ion-button (click)="openCreate()" data-testid="add-tx-btn">
            <ion-icon slot="start" name="add-outline"></ion-icon>
            Nuevo
          </ion-button>
        </ion-buttons>
      </ion-toolbar>
      <ion-toolbar>
        <ion-searchbar
          placeholder="Buscar movimientos..."
          [value]="searchText"
          (ionInput)="onSearch($event.detail.value ?? '')"
        ></ion-searchbar>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <div class="chips-row">
        <ion-chip [outline]="filterType !== undefined" (click)="setQuickType(undefined)">Todos</ion-chip>
        <ion-chip [outline]="filterType !== 'INCOME'" (click)="setQuickType('INCOME')">Ingresos</ion-chip>
        <ion-chip [outline]="filterType !== 'EXPENSE'" (click)="setQuickType('EXPENSE')">Gastos</ion-chip>
        <ion-chip [outline]="filterType !== 'TRANSFER'" (click)="setQuickType('TRANSFER')">Transf.</ion-chip>
        <ion-chip [outline]="filterStatus !== 'PENDING'" color="warning" (click)="togglePendingOnly()">
          Pendientes
        </ion-chip>
      </div>

      @if (filtersOpen()) {
        <ion-card class="filters-card">
          <ion-card-content>
            <ion-item>
              <ion-select label="Banco" [(ngModel)]="filterBank" (ionChange)="loadTransactions()">
                <ion-select-option [value]="undefined">Todos</ion-select-option>
                <ion-select-option value="NEQUI">Nequi</ion-select-option>
                <ion-select-option value="NU">Nu</ion-select-option>
                <ion-select-option value="CAJA_SOCIAL">Banco Caja Social</ion-select-option>
              </ion-select>
            </ion-item>
            <ion-item>
              <ion-select label="Cuenta" [(ngModel)]="filterAccountId" (ionChange)="loadTransactions()">
                <ion-select-option [value]="undefined">Todas</ion-select-option>
                @for (acc of accounts(); track acc.id) {
                  <ion-select-option [value]="acc.id">{{ acc.name }}</ion-select-option>
                }
              </ion-select>
            </ion-item>
            <ion-item>
              <ion-select label="Categoría" [(ngModel)]="filterCategoryId" (ionChange)="loadTransactions()">
                <ion-select-option [value]="undefined">Todas</ion-select-option>
                @for (cat of categories(); track cat.id) {
                  <ion-select-option [value]="cat.id">{{ cat.name }}</ion-select-option>
                }
              </ion-select>
            </ion-item>
            <ion-item>
              <ion-input label="Desde" type="date" [(ngModel)]="filterFromDate" (ionChange)="loadTransactions()"></ion-input>
            </ion-item>
            <ion-item>
              <ion-input label="Hasta" type="date" [(ngModel)]="filterToDate" (ionChange)="loadTransactions()"></ion-input>
            </ion-item>
            <ion-button fill="clear" size="small" (click)="clearFilters()">Limpiar filtros</ion-button>
          </ion-card-content>
        </ion-card>
      }

      <p class="count-label">{{ transactions().length }} movimiento(s)</p>

      @if (transactions().length === 0) {
        <ion-card>
          <ion-card-content class="empty-state">
            <p>No hay movimientos para los filtros seleccionados.</p>
          </ion-card-content>
        </ion-card>
      } @else {
        <ion-list lines="full" class="tx-list">
          @for (tx of transactions(); track tx.id) {
            <ion-item [class.voided]="tx.status === 'REVERSED' || tx.status === 'REJECTED'">
              <ion-label>
                <h2>
                  {{ tx.description }}
                  @if (tx.status !== 'CONFIRMED') {
                    <ion-badge [color]="statusColor(tx.status)">
                      {{ transactionStatusLabel(tx.status) }}
                    </ion-badge>
                  }
                </h2>
                <p>
                  {{ tx.accountName || 'Cuenta' }}
                  @if (tx.bankCode) {
                    ({{ bankLabel(tx.bankCode) }})
                  }
                  · {{ tx.categoryName || transactionTypeLabel(tx.type) }}
                </p>
                <ion-note>
                  {{ formatBogotaDateTime(tx.transactionAt) }}
                  @if (tx.sources && tx.sources.length > 0) {
                    · Origen: {{ sourceTypeLabel(tx.sources[0].sourceType) }}
                  }
                  @if (tx.reference) {
                    · Ref: {{ tx.reference }}
                  }
                </ion-note>
              </ion-label>
              <div slot="end" class="amount-col">
                <strong [class]="amountClass(tx)">
                  {{ amountPrefix(tx) }}{{ formatCopMinor(tx.amountMinor) }}
                </strong>
                <div class="row-actions">
                  <ion-button fill="clear" size="small" (click)="openEdit(tx)">
                    <ion-icon slot="icon-only" name="create-outline"></ion-icon>
                  </ion-button>
                  @if (tx.status !== 'REVERSED') {
                    <ion-button fill="clear" size="small" color="danger" (click)="onVoid(tx)">
                      <ion-icon slot="icon-only" name="ban-outline"></ion-icon>
                    </ion-button>
                  }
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
              <ion-title>{{ editingId() ? 'Editar movimiento' : 'Nuevo movimiento' }}</ion-title>
              <ion-buttons slot="end">
                <ion-button (click)="modalOpen.set(false)">Cerrar</ion-button>
              </ion-buttons>
            </ion-toolbar>
          </ion-header>
          <ion-content class="ion-padding">
            <ion-item>
              <ion-select label="Cuenta" labelPlacement="stacked" [(ngModel)]="formAccountId">
                @for (acc of accounts(); track acc.id) {
                  <ion-select-option [value]="acc.id">{{ acc.name }} ({{ bankLabel(acc.bankCode) }})</ion-select-option>
                }
              </ion-select>
            </ion-item>
            <ion-item>
              <ion-select label="Tipo" labelPlacement="stacked" [(ngModel)]="formType" (ionChange)="onTypeChange()">
                <ion-select-option value="INCOME">Ingreso</ion-select-option>
                <ion-select-option value="EXPENSE">Gasto</ion-select-option>
                <ion-select-option value="TRANSFER">Transferencia</ion-select-option>
                <ion-select-option value="REFUND">Devolución</ion-select-option>
                <ion-select-option value="ADJUSTMENT">Ajuste</ion-select-option>
              </ion-select>
            </ion-item>
            <ion-item>
              <ion-select label="Dirección" labelPlacement="stacked" [(ngModel)]="formDirection">
                <ion-select-option value="CREDIT">Crédito (entrada / pago tarjeta)</ion-select-option>
                <ion-select-option value="DEBIT">Débito (salida / compra tarjeta)</ion-select-option>
              </ion-select>
            </ion-item>
            <ion-item>
              <ion-input
                label="Monto (COP)"
                labelPlacement="stacked"
                type="text"
                placeholder="Ej. 85000"
                [(ngModel)]="formAmount"
              ></ion-input>
            </ion-item>
            <ion-item>
              <ion-select label="Categoría" labelPlacement="stacked" [(ngModel)]="formCategoryId">
                <ion-select-option [value]="''">Sin categoría</ion-select-option>
                @for (cat of categories(); track cat.id) {
                  <ion-select-option [value]="cat.id">{{ cat.name }}</ion-select-option>
                }
              </ion-select>
            </ion-item>
            @if (editingId() && formCategoryId) {
              <ion-item lines="none">
                <ion-checkbox [(ngModel)]="saveFutureRule" labelPlacement="end">
                  Guardar regla para futuras compras similares
                </ion-checkbox>
              </ion-item>
            }
            <ion-item>
              <ion-input
                label="Descripción"
                labelPlacement="stacked"
                placeholder="Ej. Compra supermercado"
                [(ngModel)]="formDescription"
              ></ion-input>
            </ion-item>
            <ion-item>
              <ion-input
                label="Referencia (opcional)"
                labelPlacement="stacked"
                [(ngModel)]="formReference"
              ></ion-input>
            </ion-item>
            <ion-item>
              <ion-input label="Fecha" labelPlacement="stacked" type="date" [(ngModel)]="formDate"></ion-input>
            </ion-item>
            <ion-item>
              <ion-select label="Estado" labelPlacement="stacked" [(ngModel)]="formStatus">
                <ion-select-option value="CONFIRMED">Confirmado</ion-select-option>
                <ion-select-option value="PENDING">Pendiente</ion-select-option>
                <ion-select-option value="REVERSED">Anulado / Reversado</ion-select-option>
                <ion-select-option value="REJECTED">Rechazado</ion-select-option>
              </ion-select>
            </ion-item>
            @if (formError()) {
              <p class="error-text">{{ formError() }}</p>
            }
            <ion-button expand="block" class="ion-margin-top" (click)="saveTransaction()">
              Guardar movimiento
            </ion-button>
          </ion-content>
        </ng-template>
      </ion-modal>
    </ion-content>
  `,
  styles: [
    `
      .chips-row {
        display: flex;
        flex-wrap: wrap;
        gap: 6px;
        margin-bottom: 10px;
      }
      .filters-card {
        margin: 0 0 12px;
      }
      .count-label {
        font-size: 0.85rem;
        color: var(--ion-color-medium);
        margin: 4px 4px 10px;
      }
      .tx-list {
        border-radius: 12px;
        overflow: hidden;
      }
      .voided {
        opacity: 0.6;
        text-decoration: line-through;
      }
      .amount-col {
        text-align: right;
        display: flex;
        flex-direction: column;
        align-items: flex-end;
      }
      .amount-income {
        color: var(--ion-color-success);
      }
      .amount-expense {
        color: var(--ion-color-danger);
      }
      .amount-neutral {
        color: var(--ion-color-medium-shade);
      }
      .row-actions {
        display: flex;
      }
      .empty-state {
        text-align: center;
      }
      .error-text {
        color: var(--ion-color-danger);
        margin: 12px 4px 0;
      }
    `,
  ],
})
export class TransactionsPage implements OnInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private sub?: Subscription;

  readonly accounts = signal<Account[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly transactions = signal<Transaction[]>([]);
  readonly filtersOpen = signal(false);
  readonly modalOpen = signal(false);
  readonly editingId = signal<string | null>(null);
  readonly formError = signal<string | null>(null);

  searchText = '';
  filterBank?: BankCode;
  filterAccountId?: string;
  filterCategoryId?: string;
  filterType?: TransactionType;
  filterStatus?: TransactionStatus;
  filterFromDate = '';
  filterToDate = '';

  formAccountId = '';
  formType: TransactionType = 'EXPENSE';
  formDirection: TransactionDirection = 'DEBIT';
  formAmount = '';
  formCategoryId = '';
  formDescription = '';
  formReference = '';
  formDate = toDateInputValue(Date.now());
  formStatus: TransactionStatus = 'CONFIRMED';
  saveFutureRule = false;

  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDateTime = formatBogotaDateTime;
  readonly bankLabel = bankLabel;
  readonly transactionTypeLabel = transactionTypeLabel;
  readonly transactionStatusLabel = transactionStatusLabel;
  readonly sourceTypeLabel = sourceTypeLabel;

  constructor() {
    addIcons({ addOutline, createOutline, banOutline, funnelOutline });
  }

  async ngOnInit(): Promise<void> {
    await this.bridge.initialize();
    this.sub = this.bridge.transactionsChanged$.subscribe(() => void this.refreshAll());
    await this.refreshAll();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  async refreshAll(): Promise<void> {
    const [accounts, categories] = await Promise.all([
      this.bridge.getAccounts(false),
      this.bridge.getCategories(),
    ]);
    this.accounts.set(accounts);
    this.categories.set(categories);
    await this.loadTransactions();
  }

  async loadTransactions(): Promise<void> {
    const filters: TransactionFilters = {
      bankCode: this.filterBank,
      accountId: this.filterAccountId,
      categoryId: this.filterCategoryId,
      type: this.filterType,
      status: this.filterStatus,
      search: this.searchText.trim() || undefined,
      fromUtcMillis: this.filterFromDate ? Date.parse(`${this.filterFromDate}T05:00:00.000Z`) : undefined,
      toUtcMillis: this.filterToDate ? Date.parse(`${this.filterToDate}T23:59:59.999-05:00`) : undefined,
    };
    this.transactions.set(await this.bridge.getTransactions(filters));
  }

  async onSearch(value: string): Promise<void> {
    this.searchText = value;
    await this.loadTransactions();
  }

  async setQuickType(type?: TransactionType): Promise<void> {
    this.filterType = type;
    await this.loadTransactions();
  }

  async togglePendingOnly(): Promise<void> {
    this.filterStatus = this.filterStatus === 'PENDING' ? undefined : 'PENDING';
    await this.loadTransactions();
  }

  async clearFilters(): Promise<void> {
    this.filterBank = undefined;
    this.filterAccountId = undefined;
    this.filterCategoryId = undefined;
    this.filterType = undefined;
    this.filterStatus = undefined;
    this.filterFromDate = '';
    this.filterToDate = '';
    this.searchText = '';
    await this.loadTransactions();
  }

  openCreate(): void {
    this.editingId.set(null);
    this.formAccountId = this.accounts()[0]?.id ?? '';
    this.formType = 'EXPENSE';
    this.formDirection = 'DEBIT';
    this.formAmount = '';
    this.formCategoryId = '';
    this.formDescription = '';
    this.formReference = '';
    this.formDate = toDateInputValue(Date.now());
    this.formStatus = 'CONFIRMED';
    this.formError.set(null);
    this.modalOpen.set(true);
  }

  openEdit(tx: Transaction): void {
    this.editingId.set(tx.id);
    this.formAccountId = tx.accountId;
    this.formType = tx.type;
    this.formDirection = tx.direction;
    this.formAmount = String(tx.amountMinor / 100);
    this.formCategoryId = tx.categoryId ?? '';
    this.formDescription = tx.description;
    this.formReference = tx.reference ?? '';
    this.formDate = toDateInputValue(tx.transactionAt);
    this.formStatus = tx.status;
    this.saveFutureRule = false;
    this.formError.set(null);
    this.modalOpen.set(true);
  }

  onTypeChange(): void {
    if (this.formType === 'INCOME' || this.formType === 'REFUND') {
      this.formDirection = 'CREDIT';
    } else if (this.formType === 'EXPENSE') {
      this.formDirection = 'DEBIT';
    }
  }

  async saveTransaction(): Promise<void> {
    try {
      this.formError.set(null);
      if (!this.formAccountId) throw new Error('Crea o selecciona una cuenta primero');
      if (!this.formDescription.trim()) throw new Error('Ingresa una descripción');
      const amountMinor = parseCopToMinor(this.formAmount, false);
      if (amountMinor <= 0) throw new Error('El monto debe ser mayor a cero');
      const transactionAt = Date.parse(`${this.formDate}T17:00:00.000Z`);
      if (!Number.isFinite(transactionAt)) throw new Error('Fecha inválida');

      const id = this.editingId();
      if (id) {
        await this.bridge.updateTransaction({
          id,
          accountId: this.formAccountId,
          type: this.formType,
          direction: this.formDirection,
          amountMinor,
          categoryId: this.formCategoryId || '',
          description: this.formDescription,
          reference: this.formReference || '',
          transactionAt,
          status: this.formStatus,
        });
        if (this.saveFutureRule && this.formCategoryId) {
          await this.bridge.createClassificationRule({
            pattern: this.formDescription.trim(),
            matchType: 'CONTAINS',
            categoryId: this.formCategoryId,
            priority: 95,
          });
        }
      } else {
        await this.bridge.createTransaction({
          accountId: this.formAccountId,
          type: this.formType,
          direction: this.formDirection,
          amountMinor,
          categoryId: this.formCategoryId || undefined,
          description: this.formDescription,
          reference: this.formReference || undefined,
          transactionAt,
          status: this.formStatus,
        });
      }
      this.modalOpen.set(false);
      await this.loadTransactions();
    } catch (err) {
      this.formError.set(err instanceof Error ? err.message : 'Error guardando el movimiento');
    }
  }

  async onVoid(tx: Transaction): Promise<void> {
    await this.bridge.voidTransaction(tx.id);
    await this.loadTransactions();
  }

  statusColor(status: TransactionStatus): string {
    switch (status) {
      case 'PENDING':
        return 'warning';
      case 'REVERSED':
      case 'REJECTED':
        return 'danger';
      default:
        return 'success';
    }
  }

  amountClass(tx: Transaction): string {
    if (tx.type === 'TRANSFER' || tx.type === 'ADJUSTMENT') return 'amount-neutral';
    return tx.direction === 'CREDIT' ? 'amount-income' : 'amount-expense';
  }

  amountPrefix(tx: Transaction): string {
    if (tx.type === 'TRANSFER') return '';
    return tx.direction === 'CREDIT' ? '+' : '−';
  }
}
