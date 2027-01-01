import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import {
  AlertController,
  IonBadge,
  IonButton,
  IonButtons,
  IonCheckbox,
  IonChip,
  IonContent,
  IonFab,
  IonFabButton,
  IonHeader,
  IonIcon,
  IonInfiniteScroll,
  IonInfiniteScrollContent,
  IonInput,
  IonItem,
  IonLabel,
  IonList,
  IonModal,
  IonSearchbar,
  IonSelect,
  IonSelectOption,
  IonTitle,
  IonToggle,
  IonToolbar,
  ToastController,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import {
  addOutline,
  bagHandleOutline,
  banOutline,
  carOutline,
  cashOutline,
  closeOutline,
  createOutline,
  ellipsisHorizontalCircleOutline,
  flashOutline,
  funnelOutline,
  gameControllerOutline,
  giftOutline,
  homeOutline,
  medkitOutline,
  pawOutline,
  pricetagOutline,
  receiptOutline,
  repeatOutline,
  restaurantOutline,
  schoolOutline,
  storefrontOutline,
  swapHorizontalOutline,
  trendingUpOutline,
  walletOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import {
  Account,
  AccountType,
  BankCode,
  Category,
  Transaction,
  TransactionDirection,
  TransactionFilters,
  TransactionStatus,
  TransactionType,
} from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { EmptyStateComponent } from '../../shared/components/empty-state.component';
import {
  SheetPickerModalComponent,
  SheetPickerOption,
} from '../../shared/components/sheet-picker-modal.component';
import { PluralEsPipe } from '../../shared/pipes/plural-es.pipe';
import {
  bankShortCode,
  bogotaEndOfDayUtc,
  bogotaStartOfDayUtc,
  cleanTransactionTitle,
  computeGmfMinor,
  formatAccountLabel,
  formatBogotaDateTime,
  formatBogotaTime,
  formatCopInputMask,
  formatCopMinor,
  formatRelativeDayHeader,
  parseCopToMinor,
  sourceTypeLabel,
  toDateInputValue,
  transactionStatusLabel,
  transactionTypeLabel,
} from '../../shared/utils/format.utils';

interface GroupedTransactions {
  label: string;
  items: Transaction[];
}

@Component({
  selector: 'app-transactions',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    EmptyStateComponent,
    SheetPickerModalComponent,
    PluralEsPipe,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonButtons,
    IonButton,
    IonIcon,
    IonContent,
    IonFab,
    IonFabButton,
    IonSearchbar,
    IonCheckbox,
    IonToggle,
    IonChip,
    IonList,
    IonItem,
    IonLabel,
    IonBadge,
    IonModal,
    IonInput,
    IonInfiniteScroll,
    IonInfiniteScrollContent,
    IonSelect,
    IonSelectOption,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-title>Movimientos</ion-title>
        <ion-buttons slot="end">
          <ion-button
            fill="clear"
            class="filter-btn"
            (click)="filtersOpen.set(!filtersOpen())"
            aria-label="Filtros"
          >
            <ion-icon slot="icon-only" name="funnel-outline"></ion-icon>
            @if (activeAdvancedFilters() > 0) {
              <ion-badge color="primary" class="filter-badge tabular-nums" data-testid="active-filter-badge">
                {{ activeAdvancedFilters() }}
              </ion-badge>
            }
          </ion-button>
        </ion-buttons>
      </ion-toolbar>
      <ion-toolbar class="search-toolbar">
        <ion-searchbar
          placeholder="Buscar por descripción o referencia..."
          [value]="searchText"
          (ionInput)="onSearchInput($event.detail.value ?? '')"
          (ionClear)="onSearch('')"
        ></ion-searchbar>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <ion-fab slot="fixed" vertical="bottom" horizontal="end">
        <ion-fab-button
          color="primary"
          (click)="openCreate()"
          aria-label="Crear nuevo movimiento"
          data-testid="add-tx-btn"
        >
          <ion-icon name="add-outline"></ion-icon>
        </ion-fab-button>
      </ion-fab>
      <div class="page-wrap">
        <div class="chips-scroll">
          <ion-chip [outline]="filterType !== undefined || filterStatus !== undefined" (click)="setQuickType(undefined)">
            Todos
          </ion-chip>
          <ion-chip [outline]="filterType !== 'INCOME'" (click)="setQuickType('INCOME')">
            Ingresos
          </ion-chip>
          <ion-chip [outline]="filterType !== 'EXPENSE'" (click)="setQuickType('EXPENSE')">
            Gastos
          </ion-chip>
          <ion-chip [outline]="filterType !== 'TRANSFER'" (click)="setQuickType('TRANSFER')">
            Transferencias
          </ion-chip>
          <ion-chip [outline]="filterStatus !== 'PENDING'" color="warning" (click)="togglePendingOnly()">
            {{ pendingCount() > 0 ? 'Pendientes (' + pendingCount() + ')' : 'Pendientes' }}
          </ion-chip>
        </div>

        @if (filtersOpen()) {
          <div class="grouped-card filters-box">
            <ion-list lines="full">
              <ion-item>
                <ion-select label="Banco" okText="Aceptar" cancelText="Cancelar" [(ngModel)]="filterBank" (ionChange)="loadTransactions()">
                  <ion-select-option [value]="undefined">Todos</ion-select-option>
                  <ion-select-option value="NEQUI">Nequi</ion-select-option>
                  <ion-select-option value="NU">Nu</ion-select-option>
                  <ion-select-option value="CAJA_SOCIAL">Banco Caja Social</ion-select-option>
                  <ion-select-option value="CASH">Efectivo</ion-select-option>
                </ion-select>
              </ion-item>
              <ion-item>
                <ion-select label="Cuenta" okText="Aceptar" cancelText="Cancelar" [(ngModel)]="filterAccountId" (ionChange)="loadTransactions()">
                  <ion-select-option [value]="undefined">Todas</ion-select-option>
                  @for (acc of accounts(); track acc.id) {
                    <ion-select-option [value]="acc.id">{{ formatAccountLabel(acc.name, acc.bankCode) }}</ion-select-option>
                  }
                </ion-select>
              </ion-item>
              <ion-item>
                <ion-select label="Categoría" okText="Aceptar" cancelText="Cancelar" [(ngModel)]="filterCategoryId" (ionChange)="loadTransactions()">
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
              <ion-item>
                <ion-label>Incluir cuentas archivadas</ion-label>
                <ion-toggle
                  slot="end"
                  [checked]="filterIncludeArchived"
                  (ionChange)="onToggleIncludeArchived($event.detail.checked)"
                ></ion-toggle>
              </ion-item>
            </ion-list>
            <div class="filters-footer">
              <ion-button fill="clear" size="small" (click)="clearFilters()">Limpiar filtros</ion-button>
            </div>
          </div>
        }

        <p class="count-label tabular-nums">
          {{ transactions().length | pluralEs:'movimiento':'movimientos' }}
        </p>

        @if (transactions().length === 0) {
          <div class="grouped-card">
            @if (!hasAnyTransactions() && !hasAnyActiveFilters()) {
              <app-empty-state
                icon="receipt-outline"
                title="Sin movimientos aún"
                description="Registra tu primer ingreso, gasto o transferencia para empezar."
                actionLabel="Registrar movimiento"
                (actionClick)="openCreate()"
              ></app-empty-state>
            } @else {
              <app-empty-state
                icon="receipt-outline"
                title="Sin resultados"
                description="No hay movimientos que coincidan con los filtros seleccionados."
                actionLabel="Limpiar filtros"
                (actionClick)="clearFilters()"
              ></app-empty-state>
            }
          </div>
        } @else {
          @for (group of groupedTransactions(); track group.label) {
            <div class="day-header">{{ group.label }}</div>
            <div class="grouped-card">
              <ion-list lines="full">
                @for (tx of group.items; track tx.id) {
                  <ion-item
                    button
                    [detail]="false"
                    [class.voided]="tx.status === 'REVERSED' || tx.status === 'REJECTED'"
                    (click)="openDetail(tx)"
                  >
                    <div
                      class="cat-circle"
                      [style.background]="categoryColor(tx) + '20'"
                      [style.color]="categoryColor(tx)"
                      slot="start"
                    >
                      <ion-icon [name]="categoryIcon(tx)"></ion-icon>
                    </div>
                    <ion-label>
                      <h2 class="tx-title-row">
                        <span class="tx-title-text">{{ cleanTransactionTitle(tx.description, tx.bankCode) }}</span>
                        @if (tx.status !== 'CONFIRMED') {
                          <ion-badge [color]="statusColor(tx.status)">
                            {{ transactionStatusLabel(tx.status) }}
                          </ion-badge>
                        }
                      </h2>
                      <p class="tx-sub">
                        {{ formatAccountLabel(tx.accountName, tx.bankCode) }}
                        · {{ tx.categoryName || transactionTypeLabel(tx.type) }}
                        · {{ formatBogotaTime(tx.transactionAt) }}
                        @if (isAutoSource(tx)) {
                          <ion-icon name="flash-outline" class="auto-icon" aria-label="Automático"></ion-icon>
                        }
                      </p>
                    </ion-label>
                    <strong slot="end" class="tabular-nums amount-val" [class]="amountClass(tx)">
                      {{ amountPrefix(tx) }}{{ formatCopMinor(tx.amountMinor) }}
                    </strong>
                  </ion-item>
                }
              </ion-list>
            </div>
          }

          <ion-infinite-scroll
            [disabled]="!hasMorePages()"
            (ionInfinite)="loadNextPage($event)"
            data-testid="tx-infinite-scroll"
          >
            <ion-infinite-scroll-content
              loadingSpinner="crescent"
              loadingText="Cargando más movimientos..."
            ></ion-infinite-scroll-content>
          </ion-infinite-scroll>
        }
      </div>

      <!-- Detail Sheet Modal -->
      <ion-modal
        class="sheet-picker"
        [isOpen]="detailTx() !== null"
        [breakpoints]="[0, 0.5, 0.75]"
        [initialBreakpoint]="0.5"
        handleBehavior="cycle"
        (didDismiss)="detailTx.set(null)"
      >
        <ng-template>
          <ion-header>
            <ion-toolbar>
              <ion-title>Detalle del movimiento</ion-title>
              <ion-buttons slot="end">
                <ion-button fill="clear" (click)="detailTx.set(null)" aria-label="Cerrar">
                  <ion-icon slot="icon-only" name="close-outline"></ion-icon>
                </ion-button>
              </ion-buttons>
            </ion-toolbar>
          </ion-header>
          @if (detailTx(); as tx) {
            <ion-content class="ion-padding">
              <div class="detail-amount-box">
                <strong class="tabular-nums" [class]="amountClass(tx)">
                  {{ amountPrefix(tx) }}{{ formatCopMinor(tx.amountMinor) }}
                </strong>
                <span class="pill-badge">{{ transactionStatusLabel(tx.status) }}</span>
              </div>
              <div class="grouped-card">
                <ion-list lines="full">
                  <ion-item>
                    <ion-label>
                      <p>Descripción original</p>
                      <h3>{{ tx.description }}</h3>
                    </ion-label>
                  </ion-item>
                  <ion-item>
                    <ion-label>
                      <p>Cuenta y fecha</p>
                      <h3>{{ formatAccountLabel(tx.accountName, tx.bankCode) }} · {{ formatBogotaDateTime(tx.transactionAt) }}</h3>
                    </ion-label>
                  </ion-item>
                  @if (tx.sources && tx.sources.length > 0) {
                    <ion-item>
                      <ion-label>
                        <p>Origen</p>
                        <h3>{{ sourceTypeLabel(tx.sources[0].sourceType) }}</h3>
                      </ion-label>
                    </ion-item>
                  }
                  @if (tx.reference) {
                    <ion-item>
                      <ion-label>
                        <p>Referencia</p>
                        <h3>{{ tx.reference }}</h3>
                      </ion-label>
                    </ion-item>
                  }
                </ion-list>
              </div>
              <div class="detail-actions">
                <ion-button expand="block" (click)="editFromDetail(tx)">
                  <ion-icon slot="start" name="create-outline"></ion-icon>
                  Editar movimiento
                </ion-button>
                @if (tx.status !== 'REVERSED') {
                  <ion-button expand="block" fill="outline" color="danger" (click)="voidFromDetail(tx)">
                    <ion-icon slot="start" name="ban-outline"></ion-icon>
                    Anular movimiento
                  </ion-button>
                }
              </div>
            </ion-content>
          }
        </ng-template>
      </ion-modal>

      <!-- Create / Edit Modal -->
      <ion-modal [isOpen]="modalOpen()" [canDismiss]="canDismissModal" (didDismiss)="onCreateEditDismissed()">
        <ng-template>
          <ion-header>
            <ion-toolbar>
              <ion-title>{{ editingId() ? 'Editar movimiento' : 'Nuevo movimiento' }}</ion-title>
              <ion-buttons slot="end">
                <ion-button fill="clear" (click)="requestCloseModal()" aria-label="Cerrar">
                  <ion-icon slot="icon-only" name="close-outline"></ion-icon>
                </ion-button>
              </ion-buttons>
            </ion-toolbar>
          </ion-header>
          <ion-content class="ion-padding">
            @if (accounts().length === 0) {
              <div class="no-account-banner">
                <span>Necesitas crear una cuenta antes de registrar movimientos.</span>
                <ion-button size="small" fill="outline" (click)="goToCreateAccount()">
                  Crear cuenta
                </ion-button>
              </div>
            }
            <div class="type-chips-bar" role="radiogroup" aria-label="Tipo de movimiento">
              <ion-chip [outline]="formType !== 'EXPENSE'" color="danger" (click)="selectFormType('EXPENSE')">
                Gasto
              </ion-chip>
              <ion-chip [outline]="formType !== 'INCOME'" color="success" (click)="selectFormType('INCOME')">
                Ingreso
              </ion-chip>
              <ion-chip [outline]="formType !== 'TRANSFER'" color="primary" (click)="selectFormType('TRANSFER')">
                Transferencia
              </ion-chip>
              <ion-chip [outline]="formType !== 'REFUND'" (click)="selectFormType('REFUND')">
                Devolución
              </ion-chip>
              <ion-chip [outline]="formType !== 'ADJUSTMENT'" (click)="selectFormType('ADJUSTMENT')">
                Ajuste
              </ion-chip>
            </div>
            <div class="grouped-card">
              <ion-list lines="full">
                <ion-item button [detail]="true" (click)="accountPickerOpen.set(true)">
                  <ion-label>
                    <p>Cuenta</p>
                    <h3>{{ selectedAccountLabel() }}</h3>
                  </ion-label>
                </ion-item>
                @if (formType === 'TRANSFER' || formType === 'ADJUSTMENT') {
                  <ion-item>
                    <ion-select label="Dirección" labelPlacement="stacked" okText="Aceptar" cancelText="Cancelar" [(ngModel)]="formDirection" (ngModelChange)="syncFormGmfState()">
                      <ion-select-option value="CREDIT">Entrada (crédito)</ion-select-option>
                      <ion-select-option value="DEBIT">Salida (débito)</ion-select-option>
                    </ion-select>
                  </ion-item>
                }
                <ion-item>
                  <span slot="start" class="currency-prefix">$</span>
                  <ion-input
                    label="Valor (COP)"
                    labelPlacement="stacked"
                    type="text"
                    inputmode="numeric"
                    class="tabular-nums"
                    placeholder="0"
                    [ngModel]="formAmount"
                    (ngModelChange)="onAmountInput($event)"
                  ></ion-input>
                </ion-item>
                @if (shouldShowGmfOption()) {
                  <ion-item lines="none">
                    <ion-checkbox [(ngModel)]="formIncludeGmf" labelPlacement="end">
                      Registrar 4×1000 (GMF) sugerido
                    </ion-checkbox>
                  </ion-item>
                  @if (formIncludeGmf) {
                    <ion-item>
                      <span slot="start" class="currency-prefix">$</span>
                      <ion-input
                        label="Valor 4×1000 (editable, COP)"
                        labelPlacement="stacked"
                        type="text"
                        inputmode="numeric"
                        class="tabular-nums"
                        [ngModel]="formGmfAmount"
                        (ngModelChange)="onGmfAmountInput($event)"
                      ></ion-input>
                    </ion-item>
                  }
                }
                <ion-item button [detail]="true" (click)="categoryPickerOpen.set(true)">
                  <ion-label>
                    <p>Categoría</p>
                    <h3>{{ selectedCategoryLabel() }}</h3>
                  </ion-label>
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
                  <ion-select label="Estado" labelPlacement="stacked" okText="Aceptar" cancelText="Cancelar" [(ngModel)]="formStatus">
                    <ion-select-option value="CONFIRMED">Confirmado</ion-select-option>
                    <ion-select-option value="PENDING">Pendiente</ion-select-option>
                    <ion-select-option value="REVERSED">Anulado / Reversado</ion-select-option>
                    <ion-select-option value="REJECTED">Rechazado</ion-select-option>
                  </ion-select>
                </ion-item>
              </ion-list>
            </div>
            @if (formError()) {
              <p class="error-text">{{ formError() }}</p>
            }
            <ion-button expand="block" class="ion-margin-top" [disabled]="saving()" (click)="saveTransaction()">
              {{ saving() ? 'Guardando...' : 'Guardar movimiento' }}
            </ion-button>
          </ion-content>
        </ng-template>
      </ion-modal>

      <app-sheet-picker-modal
        [isOpen]="accountPickerOpen()"
        title="Seleccionar cuenta"
        [options]="accountPickerOptions()"
        [selectedValue]="formAccountId"
        (selected)="onAccountPicked($event)"
        (dismissed)="accountPickerOpen.set(false)"
      ></app-sheet-picker-modal>

      <app-sheet-picker-modal
        [isOpen]="categoryPickerOpen()"
        title="Seleccionar categoría"
        [options]="categoryPickerOptions()"
        [selectedValue]="formCategoryId"
        (selected)="onCategoryPicked($event)"
        (dismissed)="categoryPickerOpen.set(false)"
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
      .type-chips-bar {
        display: flex;
        flex-wrap: wrap;
        gap: 6px;
        margin-bottom: 12px;
      }
      .type-chips-bar ion-chip {
        margin: 0;
      }
      .search-toolbar {
        --border-width: 0 0 1px 0;
      }
      .filter-btn {
        position: relative;
      }
      .filter-badge {
        position: absolute;
        top: 2px;
        right: 2px;
        font-size: 10px;
        min-width: 15px;
        height: 15px;
        line-height: 15px;
        padding: 0 4px;
        border-radius: 999px;
      }
      .no-account-banner {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 10px;
        padding: 12px 14px;
        margin-bottom: 12px;
        border-radius: 14px;
        background: var(--app-surface-subtle);
        font-size: 13px;
      }
      .new-pill-btn {
        --border-radius: 999px;
        min-height: 34px;
        font-size: 13px;
      }
      .chips-scroll {
        display: flex;
        flex-wrap: nowrap;
        overflow-x: auto;
        gap: 8px;
        padding-bottom: 6px;
        margin-bottom: 8px;
        scrollbar-width: none;
      }
      .chips-scroll::-webkit-scrollbar {
        display: none;
      }
      .chips-scroll ion-chip {
        flex-shrink: 0;
        margin: 0;
      }
      .filters-box {
        margin-bottom: 12px;
      }
      .filters-footer {
        display: flex;
        justify-content: flex-end;
        padding: 4px 8px;
      }
      .count-label {
        font-size: 12px;
        font-weight: 500;
        color: var(--app-text-secondary);
        margin: 4px 4px 10px;
      }
      .day-header {
        font-size: 12px;
        font-weight: 700;
        color: var(--app-text-secondary);
        text-transform: capitalize;
        margin: 14px 4px 6px;
      }
      .cat-circle {
        width: 38px;
        height: 38px;
        border-radius: 12px;
        display: flex;
        align-items: center;
        justify-content: center;
        flex-shrink: 0;
      }
      .cat-circle ion-icon {
        font-size: 19px;
      }
      .tx-title-row {
        display: flex;
        align-items: center;
        gap: 6px;
        flex-wrap: wrap;
      }
      .tx-title-text {
        font-size: 14.5px;
        font-weight: 600;
      }
      .tx-sub {
        display: flex;
        align-items: center;
        gap: 3px;
        flex-wrap: wrap;
      }
      .auto-icon {
        font-size: 13px;
        color: var(--ion-color-primary);
      }
      .voided {
        opacity: 0.55;
        text-decoration: line-through;
      }
      .amount-val {
        font-size: 14.5px;
        font-weight: 700;
      }
      .amount-income {
        color: var(--app-income);
      }
      .amount-expense {
        color: var(--app-expense);
      }
      .amount-neutral {
        color: var(--app-text-secondary);
      }
      .detail-amount-box {
        display: flex;
        flex-direction: column;
        align-items: center;
        gap: 8px;
        padding: 12px 0 16px;
      }
      .detail-amount-box strong {
        font-size: 30px;
        font-weight: 800;
      }
      .detail-actions {
        display: flex;
        flex-direction: column;
        gap: 8px;
        margin-top: 12px;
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
export class TransactionsPage implements OnInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly alertCtrl = inject(AlertController);
  private readonly toastCtrl = inject(ToastController);
  private sub?: Subscription;
  private routeSub?: Subscription;
  private searchTimer?: ReturnType<typeof setTimeout>;
  private initialFormSnapshot = '';
  private returnToDetailTx: Transaction | null = null;
  private closedBySave = false;

  readonly accounts = signal<Account[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly transactions = signal<Transaction[]>([]);
  readonly pendingCount = signal<number>(0);
  readonly activeAdvancedFilters = signal<number>(0);
  readonly hasAnyTransactions = signal<boolean>(false);
  readonly hasMorePages = signal<boolean>(false);
  private readonly pageSize = 100;
  private currentOffset = 0;
  readonly filtersOpen = signal(false);
  readonly modalOpen = signal(false);
  readonly saving = signal(false);
  readonly detailTx = signal<Transaction | null>(null);
  readonly editingId = signal<string | null>(null);
  readonly formError = signal<string | null>(null);
  readonly accountPickerOpen = signal(false);
  readonly categoryPickerOpen = signal(false);

  readonly groupedTransactions = computed<GroupedTransactions[]>(() => {
    const map = new Map<string, Transaction[]>();
    for (const tx of this.transactions()) {
      const label = formatRelativeDayHeader(tx.transactionAt);
      const bucket = map.get(label);
      if (bucket) {
        bucket.push(tx);
      } else {
        map.set(label, [tx]);
      }
    }
    return [...map.entries()].map(([label, items]) => ({ label, items }));
  });

  readonly accountPickerOptions = computed<SheetPickerOption[]>(() =>
    this.accounts().map((a) => ({
      value: a.id,
      label: formatAccountLabel(a.name, a.bankCode),
      badgeText: bankShortCode(a.bankCode),
      color:
        a.bankCode === 'NEQUI'
          ? '#db2777'
          : a.bankCode === 'NU'
            ? '#7c3aed'
            : a.bankCode === 'CASH'
              ? '#15803d'
              : '#1d4ed8',
    })),
  );

  categoryPickerOptions(): SheetPickerOption[] {
    return [
      { value: '', label: 'Sin categoría', icon: 'pricetag-outline', color: '#9ca3af' },
      ...this.categoriesForFormType().map((c) => ({
        value: c.id,
        label: c.name,
        icon: c.icon,
        color: c.color,
      })),
      {
        value: '__CREATE_CATEGORY__',
        label: '+ Crear nueva categoría',
        icon: 'add-outline',
        color: '#0f766e',
      },
    ];
  }

  searchText = '';
  filterBank?: BankCode;
  filterAccountId?: string;
  filterAccountType?: AccountType;
  filterCategoryId?: string;
  filterType?: TransactionType;
  filterTypes?: TransactionType[];
  filterStatus?: TransactionStatus;
  filterFromDate = '';
  filterToDate = '';
  filterIncludeArchived = false;
  private pendingOpenCreate = false;

  formAccountId = '';
  formType: TransactionType = 'EXPENSE';
  formDirection: TransactionDirection = 'DEBIT';
  formAmount = '';
  formCategoryId = '';
  formDescription = '';
  formReference = '';
  formDate = toDateInputValue(Date.now());
  formStatus: TransactionStatus = 'CONFIRMED';
  private originalTransactionAt: number | null = null;
  private originalFormDate = '';
  saveFutureRule = false;
  formIncludeGmf = true;
  formGmfAmount = '';
  private formGmfManuallyEdited = false;

  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDateTime = formatBogotaDateTime;
  readonly formatBogotaTime = formatBogotaTime;
  readonly formatAccountLabel = formatAccountLabel;
  readonly cleanTransactionTitle = cleanTransactionTitle;
  readonly transactionTypeLabel = transactionTypeLabel;
  readonly transactionStatusLabel = transactionStatusLabel;
  readonly sourceTypeLabel = sourceTypeLabel;

  constructor() {
    addIcons({
      addOutline,
      createOutline,
      banOutline,
      funnelOutline,
      closeOutline,
      flashOutline,
      receiptOutline,
      pricetagOutline,
      restaurantOutline,
      carOutline,
      homeOutline,
      medkitOutline,
      schoolOutline,
      gameControllerOutline,
      repeatOutline,
      bagHandleOutline,
      pawOutline,
      cashOutline,
      trendingUpOutline,
      storefrontOutline,
      giftOutline,
      walletOutline,
      swapHorizontalOutline,
      ellipsisHorizontalCircleOutline,
    });
  }

  async ngOnInit(): Promise<void> {
    await this.bridge.initialize();
    this.sub = this.bridge.transactionsChanged$.subscribe(() => void this.refreshAll());
    const consumedInitial = this.applyQueryParams(this.route.snapshot.queryParamMap);
    if (consumedInitial) {
      this.clearUrlQueryParams();
    }
    let firstEmit = true;
    this.routeSub = this.route.queryParamMap.subscribe((params) => {
      if (firstEmit) {
        firstEmit = false;
        return;
      }
      if (this.applyQueryParams(params)) {
        this.clearUrlQueryParams();
        void this.loadTransactions();
      }
    });
    await this.refreshAll();
    if (this.pendingOpenCreate) {
      this.pendingOpenCreate = false;
      this.openCreate();
    }
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
    this.routeSub?.unsubscribe();
    if (this.searchTimer) {
      clearTimeout(this.searchTimer);
    }
  }

  async refreshAll(): Promise<void> {
    const [accounts, categories, openPending] = await Promise.all([
      this.bridge.getAccounts(this.filterIncludeArchived),
      this.bridge.getCategories(),
      this.bridge.getTransactions({ status: 'PENDING' }),
    ]);
    this.accounts.set(accounts);
    this.categories.set(categories);
    this.pendingCount.set(openPending.length);
    await this.loadTransactions();
  }

  async loadTransactions(): Promise<void> {
    this.activeAdvancedFilters.set(this.countAdvancedFilters());
    this.currentOffset = 0;
    const rawList = await this.bridge.getTransactions(this.buildBaseQuery(0));
    const filtered = this.applyClientSideMultiFilters(rawList);
    this.transactions.set(filtered);
    this.currentOffset = rawList.length;
    this.hasMorePages.set(rawList.length === this.pageSize);
    if (filtered.length > 0) {
      this.hasAnyTransactions.set(true);
    } else if (this.hasAnyActiveFilters()) {
      const all = await this.bridge.getTransactions({
        includeArchivedAccounts: this.filterIncludeArchived,
        limit: 1,
      });
      this.hasAnyTransactions.set(all.length > 0);
    } else {
      this.hasAnyTransactions.set(false);
    }
  }

  async loadNextPage(event: CustomEvent): Promise<void> {
    try {
      const rawNext = await this.bridge.getTransactions(this.buildBaseQuery(this.currentOffset));
      const nextFiltered = this.applyClientSideMultiFilters(rawNext);
      if (nextFiltered.length > 0) {
        const existingIds = new Set(this.transactions().map((t) => t.id));
        this.transactions.set([
          ...this.transactions(),
          ...nextFiltered.filter((t) => !existingIds.has(t.id)),
        ]);
      }
      this.currentOffset += rawNext.length;
      this.hasMorePages.set(rawNext.length === this.pageSize);
    } finally {
      const target = event.target as { complete?: () => void } | null;
      target?.complete?.();
    }
  }

  private buildBaseQuery(offset: number): TransactionFilters {
    return {
      bankCode: this.filterBank,
      accountId: this.filterAccountId,
      categoryId: this.filterCategoryId,
      type: this.filterTypes && this.filterTypes.length > 0 ? undefined : this.filterType,
      status: this.filterStatus,
      search: this.searchText.trim() || undefined,
      fromUtcMillis: this.filterFromDate ? bogotaStartOfDayUtc(this.filterFromDate) : undefined,
      toUtcMillis: this.filterToDate ? bogotaEndOfDayUtc(this.filterToDate) : undefined,
      includeArchivedAccounts: this.filterIncludeArchived,
      limit: this.pageSize,
      offset,
    };
  }

  private applyClientSideMultiFilters(list: Transaction[]): Transaction[] {
    let result = list;
    if (this.filterAccountType) {
      const matchingIds = new Set(
        this.accounts()
          .filter((a) => a.type === this.filterAccountType)
          .map((a) => a.id),
      );
      result = result.filter((tx) => matchingIds.has(tx.accountId));
    }
    if (this.filterTypes && this.filterTypes.length > 0) {
      const allowed = new Set(this.filterTypes);
      result = result.filter((tx) => allowed.has(tx.type));
    }
    return result;
  }

  async onToggleIncludeArchived(checked: boolean): Promise<void> {
    this.filterIncludeArchived = checked;
    await this.refreshAll();
  }

  hasAnyActiveFilters(): boolean {
    return Boolean(
      this.filterBank ||
        this.filterAccountId ||
        this.filterAccountType ||
        this.filterCategoryId ||
        this.filterType ||
        (this.filterTypes && this.filterTypes.length > 0) ||
        this.filterStatus ||
        this.filterFromDate ||
        this.filterToDate ||
        this.filterIncludeArchived ||
        this.searchText.trim(),
    );
  }

  onSearchInput(value: string): void {
    this.searchText = value;
    if (this.searchTimer) {
      clearTimeout(this.searchTimer);
    }
    this.searchTimer = setTimeout(() => {
      void this.loadTransactions();
    }, 250);
  }

  async onSearch(value: string): Promise<void> {
    if (this.searchTimer) {
      clearTimeout(this.searchTimer);
      this.searchTimer = undefined;
    }
    this.searchText = value;
    await this.loadTransactions();
  }

  async setQuickType(type?: TransactionType): Promise<void> {
    this.filterType = type;
    if (type === undefined) {
      this.filterStatus = undefined;
    }
    await this.loadTransactions();
  }

  async togglePendingOnly(): Promise<void> {
    this.filterStatus = this.filterStatus === 'PENDING' ? undefined : 'PENDING';
    await this.loadTransactions();
  }

  async clearFilters(): Promise<void> {
    this.filterBank = undefined;
    this.filterAccountId = undefined;
    this.filterAccountType = undefined;
    this.filterCategoryId = undefined;
    this.filterType = undefined;
    this.filterTypes = undefined;
    this.filterStatus = undefined;
    this.filterFromDate = '';
    this.filterToDate = '';
    this.filterIncludeArchived = false;
    this.searchText = '';
    await this.refreshAll();
  }

  openDetail(tx: Transaction): void {
    this.detailTx.set(tx);
  }

  editFromDetail(tx: Transaction): void {
    this.returnToDetailTx = tx;
    this.detailTx.set(null);
    this.openEdit(tx);
  }

  voidFromDetail(tx: Transaction): void {
    void this.onVoid(tx);
  }

  onAmountInput(value: string): void {
    this.formAmount = formatCopInputMask(value ?? '');
    if (!this.formGmfManuallyEdited) {
      this.syncFormGmfAmount();
    }
  }

  onAccountPicked(accountId: string): void {
    this.formAccountId = accountId;
    this.formGmfManuallyEdited = false;
    this.syncFormGmfState();
  }

  onGmfAmountInput(value: string): void {
    this.formGmfManuallyEdited = true;
    this.formGmfAmount = formatCopInputMask(value ?? '');
  }

  shouldShowGmfOption(): boolean {
    if (this.editingId()) return false;
    if (this.formDirection !== 'DEBIT') return false;
    if (this.formType !== 'TRANSFER' && this.formType !== 'EXPENSE') return false;
    const acc = this.accounts().find((a) => a.id === this.formAccountId);
    return Boolean(acc?.gmfEnabled);
  }

  syncFormGmfState(): void {
    if (this.shouldShowGmfOption()) {
      this.formIncludeGmf = true;
      this.syncFormGmfAmount();
    } else {
      this.formIncludeGmf = false;
      this.formGmfAmount = '';
    }
  }

  private syncFormGmfAmount(): void {
    try {
      const minor = parseCopToMinor(this.formAmount || '0', false);
      const gmf = computeGmfMinor(minor);
      this.formGmfAmount = gmf > 0 ? formatCopInputMask(String(gmf / 100).replace('.', ',')) : '';
    } catch {
      this.formGmfAmount = '';
    }
  }

  selectedAccountLabel(): string {
    const acc = this.accounts().find((a) => a.id === this.formAccountId);
    return acc ? formatAccountLabel(acc.name, acc.bankCode) : 'Seleccionar cuenta';
  }

  selectedCategoryLabel(): string {
    if (!this.formCategoryId) return 'Sin categoría';
    return this.categories().find((c) => c.id === this.formCategoryId)?.name ?? 'Sin categoría';
  }

  categoryIcon(tx: Transaction): string {
    if (tx.type === 'TRANSFER') return 'swap-horizontal-outline';
    const cat = this.categories().find((c) => c.id === tx.categoryId);
    return cat?.icon ?? 'pricetag-outline';
  }

  categoryColor(tx: Transaction): string {
    if (tx.type === 'TRANSFER') return '#6366f1';
    const cat = this.categories().find((c) => c.id === tx.categoryId);
    return cat?.color ?? '#9ca3af';
  }

  isAutoSource(tx: Transaction): boolean {
    const src = tx.sources?.[0]?.sourceType?.toUpperCase() ?? '';
    return src.includes('NOTIFICATION') || src.includes('SMS') || src.includes('RECEIPT');
  }

  selectFormType(type: TransactionType): void {
    this.formType = type;
    this.onTypeChange();
    this.syncFormGmfState();
  }

  async onCategoryPicked(val: string): Promise<void> {
    if (val === '__CREATE_CATEGORY__') {
      this.categoryPickerOpen.set(false);
      await this.promptQuickCreateCategory();
      return;
    }
    this.formCategoryId = val;
  }

  private async promptQuickCreateCategory(): Promise<void> {
    const catType = this.formType === 'INCOME' || this.formType === 'REFUND' ? 'INCOME' : 'EXPENSE';
    const alert = await this.alertCtrl.create({
      header: catType === 'INCOME' ? 'Nueva categoría de ingreso' : 'Nueva categoría de gasto',
      inputs: [
        {
          name: 'name',
          type: 'text',
          placeholder: 'Nombre de la categoría',
        },
      ],
      buttons: [
        { text: 'Cancelar', role: 'cancel' },
        {
          text: 'Crear',
          handler: (data: { name?: string }) => {
            const clean = (data?.name ?? '').trim();
            if (!clean) return false;
            void this.createQuickCategory(clean, catType);
            return true;
          },
        },
      ],
    });
    await alert.present();
  }

  private async createQuickCategory(name: string, type: 'INCOME' | 'EXPENSE'): Promise<void> {
    try {
      const created = await this.bridge.createCategory({
        name,
        type,
        icon: 'pricetag-outline',
        color: type === 'INCOME' ? '#15803d' : '#2563eb',
      });
      this.categories.set(await this.bridge.getCategories());
      this.formCategoryId = created.id;
      await this.showToast('Categoría creada');
    } catch (err) {
      this.formError.set(err instanceof Error ? err.message : 'Error creando categoría');
    }
  }

  openCreate(): void {
    this.returnToDetailTx = null;
    this.closedBySave = false;
    this.editingId.set(null);
    this.formAccountId = this.accounts()[0]?.id ?? '';
    this.formType = 'EXPENSE';
    this.formDirection = 'DEBIT';
    this.formAmount = '';
    this.formCategoryId = '';
    this.formDescription = '';
    this.formReference = '';
    this.formDate = toDateInputValue(Date.now());
    this.originalTransactionAt = null;
    this.originalFormDate = '';
    this.formStatus = 'CONFIRMED';
    this.saveFutureRule = false;
    this.formGmfManuallyEdited = false;
    this.syncFormGmfState();
    this.formError.set(null);
    this.initialFormSnapshot = this.formSnapshot();
    this.modalOpen.set(true);
  }

  openEdit(tx: Transaction): void {
    this.closedBySave = false;
    this.editingId.set(tx.id);
    this.formAccountId = tx.accountId;
    this.formType = tx.type;
    this.formDirection = tx.direction;
    this.formAmount = formatCopInputMask(String(tx.amountMinor / 100).replace('.', ','));
    this.formCategoryId = tx.categoryId ?? '';
    this.formDescription = tx.description;
    this.formReference = tx.reference ?? '';
    this.formDate = toDateInputValue(tx.transactionAt);
    this.originalTransactionAt = tx.transactionAt;
    this.originalFormDate = this.formDate;
    this.formStatus = tx.status;
    this.saveFutureRule = false;
    this.formIncludeGmf = false;
    this.formGmfAmount = '';
    this.formGmfManuallyEdited = false;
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
      message: 'Tienes cambios sin guardar en este movimiento.',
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

  onCreateEditDismissed(): void {
    this.modalOpen.set(false);
    if (!this.closedBySave && this.returnToDetailTx) {
      const tx = this.returnToDetailTx;
      this.returnToDetailTx = null;
      this.detailTx.set(tx);
    } else {
      this.returnToDetailTx = null;
    }
    this.closedBySave = false;
  }

  async goToCreateAccount(): Promise<void> {
    if (await this.canDismissModal()) {
      this.returnToDetailTx = null;
      this.modalOpen.set(false);
      void this.router.navigate(['/tabs/accounts']);
    }
  }

  onTypeChange(): void {
    if (this.formType === 'INCOME' || this.formType === 'REFUND') {
      this.formDirection = 'CREDIT';
    } else if (this.formType === 'EXPENSE') {
      this.formDirection = 'DEBIT';
    }
    if (this.formCategoryId) {
      const allowed = this.categoriesForFormType();
      if (!allowed.some((c) => c.id === this.formCategoryId)) {
        this.formCategoryId = '';
      }
    }
  }

  async saveTransaction(): Promise<void> {
    if (this.saving()) return;
    try {
      this.saving.set(true);
      this.formError.set(null);
      if (!this.formAccountId) throw new Error('Crea o selecciona una cuenta primero');
      if (!this.formDescription.trim()) throw new Error('Ingresa una descripción');
      const amountMinor = parseCopToMinor(this.formAmount, false);
      if (amountMinor <= 0) throw new Error('El monto debe ser mayor a cero');
      const id = this.editingId();
      let transactionAt: number;
      if (id && this.originalTransactionAt !== null) {
        if (this.formDate === this.originalFormDate) {
          transactionAt = this.originalTransactionAt;
        } else {
          // Preserve original Bogota time-of-day when only the calendar date changes.
          const bogotaOrig = new Date(this.originalTransactionAt - 5 * 60 * 60 * 1000);
          const hh = String(bogotaOrig.getUTCHours()).padStart(2, '0');
          const mm = String(bogotaOrig.getUTCMinutes()).padStart(2, '0');
          const ss = String(bogotaOrig.getUTCSeconds()).padStart(2, '0');
          transactionAt = Date.parse(`${this.formDate}T${hh}:${mm}:${ss}-05:00`);
        }
      } else if (this.formDate === toDateInputValue(Date.now())) {
        transactionAt = Date.now();
      } else {
        transactionAt = Date.parse(`${this.formDate}T12:00:00-05:00`);
      }
      if (!Number.isFinite(transactionAt)) throw new Error('Fecha inválida');
      let ruleSaved = false;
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
          ruleSaved = true;
        }
      } else {
        const shouldRecordGmf =
          this.shouldShowGmfOption() &&
          this.formIncludeGmf &&
          (this.formStatus === 'CONFIRMED' || this.formStatus === 'PENDING');
        const gmfMinor =
          shouldRecordGmf && this.formGmfAmount.trim() !== ''
            ? parseCopToMinor(this.formGmfAmount, false)
            : 0;
        const created = await this.bridge.createTransaction({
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
        if (shouldRecordGmf && gmfMinor > 0) {
          const gmfCatId = this.categories().find((c) => c.id === 'exp-gmf-4x1000')?.id;
          await this.bridge.createTransaction({
            accountId: this.formAccountId,
            type: 'EXPENSE',
            direction: 'DEBIT',
            amountMinor: gmfMinor,
            categoryId: gmfCatId,
            description: `4×1000 · ${this.formDescription.trim()}`,
            reference: `GMF-${created.id.slice(0, 8)}`,
            transactionAt,
            status: this.formStatus,
          });
        }
      }
      this.initialFormSnapshot = this.formSnapshot();
      this.closedBySave = true;
      this.returnToDetailTx = null;
      this.modalOpen.set(false);
      await this.refreshAll();
      const message = id
        ? ruleSaved
          ? 'Movimiento actualizado y regla guardada'
          : 'Movimiento actualizado'
        : 'Movimiento registrado';
      await this.showToast(message);
    } catch (err) {
      this.formError.set(err instanceof Error ? err.message : 'Error guardando el movimiento');
    } finally {
      this.saving.set(false);
    }
  }

  async onVoid(tx: Transaction): Promise<void> {
    const alert = await this.alertCtrl.create({
      header: 'Anular movimiento',
      message: `¿Deseas anular "${cleanTransactionTitle(tx.description, tx.bankCode)}" (${formatCopMinor(tx.amountMinor)})? Se excluirá de los saldos.`,
      buttons: [
        { text: 'Cancelar', role: 'cancel' },
        {
          text: 'Anular',
          role: 'destructive',
          handler: () => {
            void this.performVoid(tx);
          },
        },
      ],
    });
    await alert.present();
  }

  private async performVoid(tx: Transaction): Promise<void> {
    const previousStatus: TransactionStatus = tx.status === 'PENDING' ? 'PENDING' : 'CONFIRMED';
    await this.bridge.voidTransaction(tx.id);
    if (this.detailTx()?.id === tx.id) {
      this.detailTx.set(null);
    }
    await this.refreshAll();
    const toast = await this.toastCtrl.create({
      message: 'Movimiento anulado',
      duration: 4000,
      color: 'warning',
      buttons: [
        {
          text: 'Deshacer',
          handler: () => {
            void this.undoVoid(tx.id, previousStatus);
          },
        },
      ],
    });
    await toast.present();
  }

  private async undoVoid(id: string, restoreStatus: TransactionStatus): Promise<void> {
    await this.bridge.updateTransaction({ id, status: restoreStatus });
    await this.refreshAll();
    await this.showToast('Movimiento restaurado');
  }

  private applyQueryParams(params: { get(name: string): string | null }): boolean {
    const reset = params.get('resetFilters') === '1';
    const st = params.get('status');
    const type = params.get('type');
    const typesParam = params.get('types');
    const accountId = params.get('accountId');
    const accountType = params.get('accountType');
    const categoryId = params.get('categoryId');
    const fromDate = params.get('fromDate');
    const toDate = params.get('toDate');
    const includeArchived = params.get('includeArchived') === '1';
    const openCreate = params.get('openCreate') === '1';

    if (
      !reset &&
      !st &&
      !type &&
      !typesParam &&
      !accountId &&
      !accountType &&
      !categoryId &&
      !fromDate &&
      !toDate &&
      !includeArchived &&
      !openCreate
    ) {
      return false;
    }
    if (reset) {
      this.filterBank = undefined;
      this.filterAccountId = undefined;
      this.filterAccountType = undefined;
      this.filterCategoryId = undefined;
      this.filterType = undefined;
      this.filterTypes = undefined;
      this.filterStatus = undefined;
      this.filterFromDate = '';
      this.filterToDate = '';
      this.filterIncludeArchived = false;
      this.searchText = '';
    }
    if (st === 'PENDING' || st === 'CONFIRMED' || st === 'REVERSED' || st === 'REJECTED') {
      this.filterStatus = st;
    }
    if (type === 'INCOME' || type === 'EXPENSE' || type === 'TRANSFER' || type === 'REFUND' || type === 'ADJUSTMENT') {
      this.filterType = type;
    }
    if (typesParam) {
      const validTypes = new Set<TransactionType>(['INCOME', 'EXPENSE', 'TRANSFER', 'REFUND', 'ADJUSTMENT']);
      const parsed = typesParam
        .split(',')
        .map((t) => t.trim().toUpperCase() as TransactionType)
        .filter((t) => validTypes.has(t));
      if (parsed.length > 0) {
        this.filterTypes = parsed;
      }
    }
    if (accountId) {
      this.filterAccountId = accountId;
    }
    if (accountType === 'SAVINGS' || accountType === 'DEPOSIT' || accountType === 'CREDIT_CARD' || accountType === 'CASH') {
      this.filterAccountType = accountType;
    }
    if (categoryId) {
      this.filterCategoryId = categoryId;
    }
    if (fromDate && /^\d{4}-\d{2}-\d{2}$/.test(fromDate)) {
      this.filterFromDate = fromDate;
    }
    if (toDate && /^\d{4}-\d{2}-\d{2}$/.test(toDate)) {
      this.filterToDate = toDate;
    }
    if (includeArchived) {
      this.filterIncludeArchived = true;
    }
    if (openCreate) {
      this.pendingOpenCreate = true;
      if (this.accounts().length > 0) {
        this.pendingOpenCreate = false;
        this.openCreate();
      }
    }
    return true;
  }

  private clearUrlQueryParams(): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: {},
      replaceUrl: true,
    });
  }

  private countAdvancedFilters(): number {
    let count = 0;
    if (this.filterBank) count++;
    if (this.filterAccountId) count++;
    if (this.filterAccountType) count++;
    if (this.filterCategoryId) count++;
    if (this.filterTypes && this.filterTypes.length > 0) count++;
    if (this.filterFromDate) count++;
    if (this.filterToDate) count++;
    if (this.filterIncludeArchived) count++;
    return count;
  }

  private categoriesForFormType(): Category[] {
    if (this.formType === 'INCOME' || this.formType === 'REFUND') {
      return this.categories().filter((c) => c.type === 'INCOME');
    }
    if (this.formType === 'EXPENSE') {
      return this.categories().filter((c) => c.type === 'EXPENSE');
    }
    return this.categories();
  }

  private formSnapshot(): string {
    return JSON.stringify({
      accountId: this.formAccountId,
      type: this.formType,
      direction: this.formDirection,
      amount: this.formAmount,
      categoryId: this.formCategoryId,
      description: this.formDescription,
      reference: this.formReference,
      date: this.formDate,
      status: this.formStatus,
      saveFutureRule: this.saveFutureRule,
    });
  }

  private async showToast(message: string): Promise<void> {
    const toast = await this.toastCtrl.create({
      message,
      duration: 2600,
      color: 'success',
    });
    await toast.present();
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
