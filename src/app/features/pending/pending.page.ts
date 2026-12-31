import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  AlertController,
  IonBackButton,
  IonButton,
  IonButtons,
  IonCard,
  IonCardContent,
  IonChip,
  IonContent,
  IonFooter,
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
  NavController,
  ToastController,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import {
  bagHandleOutline,
  carOutline,
  cashOutline,
  checkmarkCircleOutline,
  closeOutline,
  ellipsisHorizontalCircleOutline,
  flashOutline,
  gameControllerOutline,
  giftOutline,
  homeOutline,
  medkitOutline,
  notificationsOutline,
  pawOutline,
  pricetagOutline,
  refreshOutline,
  repeatOutline,
  restaurantOutline,
  schoolOutline,
  settingsOutline,
  storefrontOutline,
  trendingUpOutline,
  walletOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import {
  Account,
  Category,
  ClassificationRule,
  PendingNotificationEvent,
  Transaction,
  TransactionDirection,
  TransactionType,
} from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { EmptyStateComponent } from '../../shared/components/empty-state.component';
import {
  SheetPickerModalComponent,
  SheetPickerOption,
} from '../../shared/components/sheet-picker-modal.component';
import {
  bankShortCode,
  cleanTransactionTitle,
  formatAccountLabel,
  formatBogotaDateTime,
  formatCopInputMask,
  formatCopMinor,
  parseCopToMinor,
} from '../../shared/utils/format.utils';

@Component({
  selector: 'app-pending',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterLink,
    EmptyStateComponent,
    SheetPickerModalComponent,
    IonHeader,
    IonToolbar,
    IonButtons,
    IonBackButton,
    IonTitle,
    IonContent,
    IonFooter,
    IonCard,
    IonCardContent,
    IonChip,
    IonList,
    IonItem,
    IonLabel,
    IonButton,
    IonIcon,
    IonNote,
    IonModal,
    IonInput,
    IonSelect,
    IonSelectOption,
    IonToggle,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-buttons slot="start">
          <ion-back-button [defaultHref]="returnTo()"></ion-back-button>
        </ion-buttons>
        <ion-title>Pendientes</ion-title>
        <ion-buttons slot="end">
          <ion-button
            fill="clear"
            routerLink="/onboarding"
            [queryParams]="{ returnTo: '/pending' }"
            aria-label="Bancos y notificaciones"
          >
            <ion-icon slot="icon-only" name="settings-outline"></ion-icon>
          </ion-button>
          <ion-button fill="clear" (click)="refreshData()" aria-label="Actualizar pendientes">
            <ion-icon slot="icon-only" name="refresh-outline"></ion-icon>
          </ion-button>
        </ion-buttons>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <div class="pending-container">
        @if (totalOpenCount() === 0) {
          <app-empty-state
            icon="checkmark-circle-outline"
            title="Todo al día"
            description="No tienes notificaciones ni movimientos pendientes por revisar."
            actionLabel="Configurar bancos y notificaciones"
            (actionClick)="goToNotificationSettings()"
          ></app-empty-state>
        } @else {
          <div class="summary-bar">
            <span class="tabular-nums" data-testid="pending-total-label">
              {{ totalOpenCount() }} {{ totalOpenCount() === 1 ? 'pendiente abierto' : 'pendientes abiertos' }}
            </span>
            @if (readyDraftEvents().length > 0) {
              <ion-button
                size="small"
                fill="solid"
                color="primary"
                [disabled]="batchApproving()"
                (click)="approveReadyDrafts()"
                data-testid="batch-approve-btn"
              >
                Aprobar listos ({{ readyDraftEvents().length }})
              </ion-button>
            }
          </div>

          @if (pendingEvents().length > 0) {
            <div class="section-label">Avisos bancarios por completar ({{ pendingEvents().length }})</div>
            <div class="grouped-card" data-testid="pending-events-list">
              <ion-list lines="full">
                @for (ev of pendingEvents(); track ev.id) {
                  <ion-item button (click)="openCompleteModal(ev)" [detail]="false">
                    <div class="bank-avatar sm" [attr.data-bank]="ev.bankCode" slot="start">
                      {{ bankShortCode(ev.bankCode) }}
                    </div>
                    <ion-label class="ion-text-wrap">
                      <h3>{{ ev.redactedSummary }}</h3>
                      <p>{{ ev.bankName }} · {{ reasonLabel(ev.reason) }}</p>
                      <ion-note class="tabular-nums">
                        {{ formatBogotaDateTime(ev.postedAtUtcMillis) }}
                        @if (ev.detectedAmountMinor) {
                          · {{ formatCopMinor(ev.detectedAmountMinor) }}
                        }
                      </ion-note>
                    </ion-label>
                    <ion-button
                      slot="end"
                      size="small"
                      fill="outline"
                      (click)="$event.stopPropagation(); openCompleteModal(ev)"
                    >
                      Revisar
                    </ion-button>
                  </ion-item>
                }
              </ion-list>
            </div>
          }

          @if (unlinkedPendingTransactions().length > 0) {
            <div class="section-label">
              Movimientos por confirmar ({{ unlinkedPendingTransactions().length }})
            </div>
            <div class="grouped-card" data-testid="pending-txs-list">
              <ion-list lines="full">
                @for (tx of unlinkedPendingTransactions(); track tx.id) {
                  <ion-item
                    button
                    [detail]="true"
                    routerLink="/tabs/transactions"
                    [queryParams]="{ status: 'PENDING', resetFilters: '1' }"
                  >
                    <div class="bank-avatar sm" [attr.data-bank]="tx.bankCode ?? 'NEQUI'" slot="start">
                      {{ bankShortCode(tx.bankCode) }}
                    </div>
                    <ion-label class="ion-text-wrap">
                      <h3>{{ cleanTransactionTitle(tx.description, tx.bankCode) }}</h3>
                      <p>{{ formatAccountLabel(tx.accountName, tx.bankCode) }}</p>
                      <ion-note class="tabular-nums">
                        {{ formatBogotaDateTime(tx.transactionAt) }}
                      </ion-note>
                    </ion-label>
                    <span slot="end" class="tx-amount tabular-nums">
                      {{ formatCopMinor(tx.amountMinor) }}
                    </span>
                  </ion-item>
                }
              </ion-list>
            </div>
          }
        }
      </div>

      <!-- Review Movement Modal -->
      <ion-modal
        [isOpen]="completingEvent() !== null"
        [canDismiss]="reviewCanDismiss"
        (didDismiss)="onReviewModalDidDismiss()"
      >
        <ng-template>
          <ion-header>
            <ion-toolbar>
              <ion-title>Revisar movimiento</ion-title>
              <ion-buttons slot="end">
                <ion-button fill="clear" (click)="requestCloseReviewModal()" aria-label="Cerrar">
                  <ion-icon slot="icon-only" name="close-outline"></ion-icon>
                </ion-button>
              </ion-buttons>
            </ion-toolbar>
          </ion-header>
          @if (completingEvent(); as ev) {
            <ion-content class="ion-padding">
              @if (ev.status !== 'PENDING') {
                <ion-card color="light">
                  <ion-card-content>
                    <strong>
                      Este movimiento ya fue {{ ev.status === 'RESOLVED' ? 'registrado' : 'descartado' }}.
                    </strong>
                    <p>{{ ev.bankName }} · {{ ev.redactedSummary }}</p>
                    <ion-button expand="block" fill="outline" (click)="navigateFromReviewToTransactions()">
                      Ver movimientos
                    </ion-button>
                  </ion-card-content>
                </ion-card>
              } @else {
                <div class="review-context-card">
                  <div class="bank-avatar" [attr.data-bank]="ev.bankCode">
                    {{ bankShortCode(ev.bankCode) }}
                  </div>
                  <div class="review-context-text">
                    <strong>{{ ev.bankName }}</strong>
                    <p>{{ ev.redactedSummary }}</p>
                    <small>{{ formatBogotaDateTime(ev.postedAtUtcMillis) }}</small>
                  </div>
                </div>

                <div class="review-amount-banner">
                  <div class="review-big-amount tabular-nums" [class.missing]="!reviewAmountMinor()">
                    {{ reviewAmountMinor() ? formatCopMinor(reviewAmountMinor()!) : amountPromptLabel() }}
                  </div>
                  @if (ev.senderName) {
                    <span class="review-counterparty">Contraparte: {{ ev.senderName }}</span>
                  }
                </div>

                @if (ev.isPossibleSelfTransfer || ev.reason === 'POSSIBLE_TRANSFER') {
                  <ion-card color="warning" class="status-banner">
                    <ion-card-content>
                      <span>
                        Posible transferencia entre tus cuentas propias. Si la confirmas como ingreso,
                        se sumará al tope anual DIAN de ingresos brutos (1.400 UVT).
                      </span>
                    </ion-card-content>
                  </ion-card>
                }

                <div class="grouped-card">
                  <ion-list lines="full">
                    <ion-item>
                      <span slot="start" class="currency-prefix">$</span>
                      <ion-input
                        [label]="amountPromptLabel()"
                        labelPlacement="stacked"
                        type="text"
                        inputmode="numeric"
                        class="tabular-nums"
                        placeholder="0"
                        [ngModel]="completeAmount"
                        (ngModelChange)="onReviewAmountInput($event)"
                      ></ion-input>
                    </ion-item>

                    <ion-item>
                      <ion-select
                        label="Sentido y tipo"
                        labelPlacement="stacked"
                        okText="Aceptar"
                        cancelText="Cancelar"
                        [(ngModel)]="completeType"
                        (ionChange)="onCompleteTypeChange()"
                      >
                        <ion-select-option value="INCOME">Entrada · Ingreso</ion-select-option>
                        <ion-select-option value="EXPENSE">Salida · Gasto</ion-select-option>
                        <ion-select-option value="TRANSFER">Transferencia propia</ion-select-option>
                        <ion-select-option value="REFUND">Entrada · Devolución</ion-select-option>
                      </ion-select>
                    </ion-item>

                    @if (accountsForCompletingBank().length === 0) {
                      <ion-item lines="full" data-testid="missing-bank-account-warning">
                        <ion-label class="ion-text-wrap">
                          <p class="error-text" style="margin: 0 0 8px;">
                            No tienes una cuenta activa de {{ ev.bankName }}. Crea una para registrar este movimiento.
                          </p>
                          <ion-button
                            size="small"
                            fill="outline"
                            (click)="navigateFromReviewToAccounts()"
                            data-testid="review-create-account-btn"
                          >
                            Crear cuenta
                          </ion-button>
                        </ion-label>
                      </ion-item>
                    } @else {
                      <ion-item>
                        <ion-select
                          label="Cuenta"
                          labelPlacement="stacked"
                          okText="Aceptar"
                          cancelText="Cancelar"
                          placeholder="Selecciona una cuenta"
                          [(ngModel)]="completeAccountId"
                        >
                          @for (acc of accountsForCompletingBank(); track acc.id) {
                            <ion-select-option [value]="acc.id">
                              {{ formatAccountLabel(acc.name, acc.bankCode) }}
                            </ion-select-option>
                          }
                        </ion-select>
                      </ion-item>
                    }

                    <ion-item>
                      <ion-input
                        label="Descripción"
                        labelPlacement="stacked"
                        type="text"
                        placeholder="Ej. Ingreso de PERSONA"
                        [(ngModel)]="completeDescription"
                      ></ion-input>
                    </ion-item>

                    <ion-item button [detail]="true" (click)="categoryPickerOpen.set(true)">
                      <ion-label>
                        <p>Categoría (opcional)</p>
                        <h3>{{ selectedCategoryLabel() }}</h3>
                      </ion-label>
                    </ion-item>
                  </ion-list>
                </div>

                @if (topCategories().length > 0) {
                  <div class="quick-cat-row">
                    @for (cat of topCategories(); track cat.id) {
                      <ion-chip
                        [outline]="completeCategoryId !== cat.id"
                        (click)="completeCategoryId = cat.id"
                      >
                        <ion-icon [name]="cat.icon" [style.color]="cat.color"></ion-icon>
                        <ion-label>{{ cat.name }}</ion-label>
                      </ion-chip>
                    }
                  </div>
                }

                @if (inlineRuleSuggestion(); as suggestion) {
                  <div class="inline-opt-in">
                    <ion-chip
                      [color]="rememberCategoryRule ? 'primary' : 'medium'"
                      [outline]="!rememberCategoryRule"
                      (click)="rememberCategoryRule = !rememberCategoryRule"
                      data-testid="remember-rule-chip"
                    >
                      <ion-icon name="pricetag-outline"></ion-icon>
                      <ion-label>
                        Recordar siempre «{{ suggestion.pattern }}» → {{ suggestion.categoryName }}
                      </ion-label>
                    </ion-chip>
                  </div>
                }

                @if (shouldOfferCalibration(ev)) {
                  <div class="grouped-card calibration-card">
                    <ion-list lines="none">
                      <ion-item>
                        <ion-label class="ion-text-wrap">
                          <h3>Guardar muestra ofuscada para calibración</h3>
                          <p>Anonimiza montos, nombres y números. Nunca activa reglas automáticamente.</p>
                        </ion-label>
                        <ion-toggle
                          slot="end"
                          [(ngModel)]="saveObfuscatedSample"
                          data-testid="save-calibration-toggle"
                        ></ion-toggle>
                      </ion-item>
                    </ion-list>
                  </div>
                }

                @if (completeError()) {
                  <p class="error-text">{{ completeError() }}</p>
                }
              }
            </ion-content>
            @if (ev.status === 'PENDING') {
              <ion-footer class="ion-padding review-footer">
                @if (ev.isPossibleSelfTransfer || ev.reason === 'POSSIBLE_TRANSFER') {
                  <ion-button
                    expand="block"
                    color="primary"
                    [disabled]="savingReview() || !reviewAmountMinor() || !completeAccountId"
                    (click)="confirmAsSelfTransfer()"
                    data-testid="confirm-self-transfer-btn"
                  >
                    Vincular como transferencia propia
                  </ion-button>
                  <ion-button
                    expand="block"
                    fill="outline"
                    color="warning"
                    class="ion-margin-top"
                    [disabled]="savingReview() || !canConfirmReview()"
                    (click)="submitCompleteEvent()"
                    data-testid="confirm-review-btn"
                  >
                    Confirmar como ingreso (afecta tope DIAN)
                  </ion-button>
                } @else {
                  <ion-button
                    expand="block"
                    color="primary"
                    [disabled]="savingReview() || !canConfirmReview()"
                    (click)="submitCompleteEvent()"
                    data-testid="confirm-review-btn"
                  >
                    {{ confirmButtonLabel() }}
                  </ion-button>
                }
                <div class="secondary-actions">
                  <ion-button fill="clear" color="danger" (click)="confirmDiscardEvent(ev)">
                    Descartar
                  </ion-button>
                  <ion-button fill="clear" color="medium" (click)="requestCloseReviewModal()">
                    Cerrar
                  </ion-button>
                </div>
              </ion-footer>
            }
          }
        </ng-template>
      </ion-modal>

      <app-sheet-picker-modal
        [isOpen]="categoryPickerOpen()"
        title="Seleccionar categoría"
        [options]="categoryPickerOptions()"
        [selectedValue]="completeCategoryId"
        (selected)="completeCategoryId = $event"
        (dismissed)="categoryPickerOpen.set(false)"
      ></app-sheet-picker-modal>
    </ion-content>
  `,
  styles: [
    `
      .pending-container {
        max-width: 600px;
        margin: 0 auto;
        padding-bottom: 24px;
      }
      .summary-bar {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
        flex-wrap: wrap;
        font-size: 13px;
        font-weight: 600;
        color: var(--app-text-secondary);
        margin: 4px 4px 10px;
      }
      .inline-opt-in {
        margin: 6px 0 8px;
      }
      .calibration-card {
        margin: 8px 0 4px;
      }
      .section-label {
        font-size: 12px;
        font-weight: 700;
        color: var(--app-text-secondary);
        margin: 14px 4px 6px;
        text-transform: uppercase;
        letter-spacing: 0.03em;
      }
      .tx-amount {
        font-size: 14px;
        font-weight: 700;
      }
      .status-banner ion-card-content {
        display: flex;
        align-items: flex-start;
        gap: 8px;
        font-size: 13px;
      }
      .review-context-card {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 12px 14px;
        background: var(--app-surface-subtle);
        border-radius: 14px;
        margin-bottom: 12px;
      }
      .review-context-text p {
        margin: 2px 0;
        font-size: 13px;
        color: var(--ion-text-color);
      }
      .review-context-text small {
        font-size: 11px;
        color: var(--app-text-secondary);
      }
      .review-amount-banner {
        text-align: center;
        padding: 6px 8px 14px;
      }
      .review-counterparty {
        display: block;
        font-size: 13px;
        color: var(--app-text-secondary);
      }
      .review-big-amount {
        font-size: 32px;
        font-weight: 800;
        letter-spacing: -0.02em;
        margin: 4px 0;
        color: var(--ion-text-color);
      }
      .review-big-amount.missing {
        font-size: 20px;
        color: var(--app-warning);
      }
      .currency-prefix {
        font-size: 16px;
        font-weight: 700;
        color: var(--app-text-secondary);
        margin-top: 16px;
        margin-right: 4px;
      }
      .quick-cat-row {
        display: flex;
        flex-wrap: wrap;
        gap: 6px;
        margin: 4px 0 8px;
      }
      .quick-cat-row ion-chip {
        margin: 0;
      }
      .review-footer {
        background: var(--app-surface);
        border-top: 1px solid var(--app-border-subtle);
      }
      .secondary-actions {
        display: flex;
        justify-content: space-between;
        margin-top: 4px;
      }
      .error-text {
        color: var(--app-expense);
        margin: 12px 4px 0;
        font-size: 13px;
      }
    `,
  ],
})
export class PendingPage implements OnInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly navCtrl = inject(NavController);
  private readonly alertCtrl = inject(AlertController);
  private readonly toastCtrl = inject(ToastController);

  private sub?: Subscription;
  private routeSub?: Subscription;
  private initialized = false;
  private requestedEventId: string | null = null;
  private openedFromNotification = false;
  private forceDismissReview = false;
  private reviewInitialSnapshot: {
    amount: string;
    description: string;
    direction: TransactionDirection | '';
    type: TransactionType | '';
    accountId: string;
    categoryId: string;
  } | null = null;

  readonly returnTo = signal<string>('/tabs/dashboard');
  readonly accounts = signal<Account[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly rules = signal<ClassificationRule[]>([]);
  readonly pendingEvents = signal<PendingNotificationEvent[]>([]);
  readonly pendingTransactions = signal<Transaction[]>([]);
  readonly completingEvent = signal<PendingNotificationEvent | null>(null);
  readonly completeError = signal<string | null>(null);
  readonly savingReview = signal<boolean>(false);
  readonly batchApproving = signal<boolean>(false);
  readonly categoryPickerOpen = signal<boolean>(false);

  completeAmount = '';
  completeDescription = '';
  completeDirection: TransactionDirection | '' = '';
  completeType: TransactionType | '' = '';
  completeAccountId = '';
  completeCategoryId = '';
  rememberCategoryRule = false;
  saveObfuscatedSample = false;

  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDateTime = formatBogotaDateTime;
  readonly formatAccountLabel = formatAccountLabel;
  readonly bankShortCode = bankShortCode;
  readonly cleanTransactionTitle = cleanTransactionTitle;

  readonly unlinkedPendingTransactions = computed(() => {
    const sourceIds = new Set(this.pendingEvents().map((e) => e.sourceIdentifier));
    return this.pendingTransactions().filter(
      (tx) => !(tx.sources ?? []).some((s) => sourceIds.has(s.sourceIdentifier)),
    );
  });

  readonly totalOpenCount = computed(
    () => this.pendingEvents().length + this.unlinkedPendingTransactions().length,
  );

  readonly readyDraftEvents = computed(() =>
    this.pendingEvents().filter(
      (ev) =>
        ev.status === 'PENDING' &&
        !ev.isPossibleSelfTransfer &&
        ev.reason !== 'POSSIBLE_TRANSFER' &&
        Boolean(ev.suggestedAccountId) &&
        Boolean(ev.detectedAmountMinor && ev.detectedAmountMinor > 0) &&
        Boolean(ev.detectedDirection) &&
        Boolean(ev.detectedType) &&
        Boolean(ev.suggestedCategoryId),
    ),
  );

  readonly accountsForCompletingBank = computed(() => {
    const ev = this.completingEvent();
    if (!ev) return [];
    const active = this.accounts().filter((a) => !a.archived);
    if (ev.bankCode === 'GOOGLE_WALLET' || ev.reason === 'GOOGLE_WALLET_REVIEW') {
      return [...active].sort(
        (a, b) => (a.type === 'CREDIT_CARD' ? 0 : 1) - (b.type === 'CREDIT_CARD' ? 0 : 1),
      );
    }
    if (
      ev.reason === 'RECEIPT_IMAGE_REVIEW' ||
      ev.sourceIdentifier.startsWith('receipt:') ||
      ev.bankCode === 'OTHER'
    ) {
      return active;
    }
    const matching = active.filter((a) => a.bankCode === ev.bankCode);
    return matching.length > 0 ? matching : active;
  });

  constructor() {
    addIcons({
      settingsOutline,
      refreshOutline,
      notificationsOutline,
      checkmarkCircleOutline,
      closeOutline,
      pricetagOutline,
      restaurantOutline,
      carOutline,
      homeOutline,
      flashOutline,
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
      ellipsisHorizontalCircleOutline,
    });
  }

  async ngOnInit(): Promise<void> {
    this.routeSub = this.route.queryParamMap.subscribe((params) => {
      const rawReturnTo = params.get('returnTo');
      if (rawReturnTo && rawReturnTo.startsWith('/') && !rawReturnTo.startsWith('//')) {
        this.returnTo.set(rawReturnTo);
      }
      const targetId = params.get('pendingEventId');
      if (targetId) {
        this.requestedEventId = targetId;
        this.openedFromNotification = true;
        if (this.initialized) {
          void this.tryAutoOpenRequestedEvent();
        }
      }
    });
    await this.bridge.initialize();
    this.initialized = true;
    this.sub = this.bridge.transactionsChanged$.subscribe(() => void this.refreshData());
    await this.refreshData();
  }

  ionViewWillLeave(): void {
    this.openedFromNotification = false;
  }

  ngOnDestroy(): void {
    this.openedFromNotification = false;
    this.sub?.unsubscribe();
    this.routeSub?.unsubscribe();
  }

  goToNotificationSettings(): void {
    void this.router.navigate(['/onboarding'], { queryParams: { returnTo: '/pending' } });
  }

  async refreshData(): Promise<void> {
    const [accounts, categories, rules, pendingTxs, pendingEvents] = await Promise.all([
      this.bridge.getAccounts(false),
      this.bridge.getCategories(),
      this.bridge.getClassificationRules().catch(() => [] as ClassificationRule[]),
      this.bridge.getTransactions({ status: 'PENDING' }),
      this.bridge.getPendingNotificationEvents(),
    ]);
    this.accounts.set(accounts);
    this.categories.set(categories);
    this.rules.set(rules);
    this.pendingTransactions.set(pendingTxs);
    this.pendingEvents.set(pendingEvents);
    await this.tryAutoOpenRequestedEvent();
  }

  shouldOfferCalibration(ev: PendingNotificationEvent): boolean {
    return (
      ev.reason === 'UNVALIDATED_FORMAT' ||
      ev.reason === 'SMS_CONFIRMATION_REQUIRED' ||
      ev.reason === 'GOOGLE_WALLET_REVIEW' ||
      ev.bankCode === 'GOOGLE_WALLET'
    );
  }

  inlineRuleSuggestion(): { pattern: string; categoryId: string; categoryName: string } | null {
    const ev = this.completingEvent();
    if (!ev || !this.completeCategoryId || this.completeType === 'TRANSFER') return null;
    if (ev.suggestedCategoryId === this.completeCategoryId) return null;
    const rawCandidate = (ev.senderName || this.completeDescription || '').trim();
    const pattern = rawCandidate.replace(/\s+/g, ' ').slice(0, 40).trim();
    if (pattern.length < 3) return null;
    const normalized = pattern.toLowerCase();
    const alreadyExists = this.rules().some((r) => r.pattern.toLowerCase() === normalized);
    if (alreadyExists) return null;
    const categoryName = this.categories().find((c) => c.id === this.completeCategoryId)?.name;
    if (!categoryName) return null;
    return { pattern, categoryId: this.completeCategoryId, categoryName };
  }

  async approveReadyDrafts(): Promise<void> {
    const drafts = this.readyDraftEvents();
    if (drafts.length === 0 || this.batchApproving()) return;
    this.batchApproving.set(true);
    let approved = 0;
    try {
      for (const ev of drafts) {
        const res = await this.bridge.resolvePendingNotificationEvent({
          id: ev.id,
          amountMinor: ev.detectedAmountMinor ?? undefined,
          accountId: ev.suggestedAccountId ?? undefined,
          direction: ev.detectedDirection ?? undefined,
          type: ev.detectedType ?? undefined,
          categoryId: ev.suggestedCategoryId ?? undefined,
          description: ev.redactedSummary,
        });
        if (res.status === 'RESOLVED') approved++;
      }
      await this.refreshData();
      const toast = await this.toastCtrl.create({
        message: `${approved} movimiento(s) aprobado(s) en lote`,
        duration: 2800,
        color: 'success',
      });
      await toast.present();
    } finally {
      this.batchApproving.set(false);
    }
  }

  async confirmAsSelfTransfer(): Promise<void> {
    this.completeType = 'TRANSFER';
    this.completeDirection = this.completingEvent()?.detectedDirection ?? 'CREDIT';
    this.completeCategoryId = '';
    this.rememberCategoryRule = false;
    await this.submitCompleteEvent();
  }

  onReviewAmountInput(value: string): void {
    this.completeAmount = formatCopInputMask(value ?? '');
  }

  reviewAmountMinor(): number | null {
    if (!this.completeAmount.trim()) return null;
    try {
      const val = parseCopToMinor(this.completeAmount, false);
      return val > 0 ? val : null;
    } catch {
      return null;
    }
  }

  amountPromptLabel(): string {
    if (this.completeDirection === 'DEBIT') return '¿Cuánto enviaste?';
    if (this.completeDirection === 'CREDIT') return '¿Cuánto recibiste?';
    return 'Valor en COP';
  }

  confirmButtonLabel(): string {
    const minor = this.reviewAmountMinor();
    return minor ? `Aceptar y registrar ${formatCopMinor(minor)}` : 'Aceptar y registrar';
  }

  canConfirmReview(): boolean {
    const minor = this.reviewAmountMinor();
    return Boolean(minor && minor > 0 && this.completeDirection && this.completeType && this.completeAccountId);
  }

  categoriesForCompletingEvent(): Category[] {
    if (this.completeType === 'INCOME' || this.completeType === 'REFUND') {
      return this.categories().filter((c) => c.type === 'INCOME');
    }
    if (this.completeType === 'EXPENSE') {
      return this.categories().filter((c) => c.type === 'EXPENSE');
    }
    return this.categories();
  }

  topCategories(): Category[] {
    return this.categoriesForCompletingEvent().slice(0, 3);
  }

  selectedCategoryLabel(): string {
    if (!this.completeCategoryId) return 'Sin categoría';
    return this.categories().find((c) => c.id === this.completeCategoryId)?.name ?? 'Sin categoría';
  }

  categoryPickerOptions(): SheetPickerOption[] {
    return [
      { value: '', label: 'Sin categoría', icon: 'pricetag-outline', color: '#9ca3af' },
      ...this.categoriesForCompletingEvent().map((c) => ({
        value: c.id,
        label: c.name,
        icon: c.icon,
        color: c.color,
      })),
    ];
  }

  isReviewDirty(): boolean {
    const snap = this.reviewInitialSnapshot;
    const ev = this.completingEvent();
    if (!snap || !ev || ev.status !== 'PENDING') return false;
    return (
      this.completeAmount !== snap.amount ||
      this.completeDescription !== snap.description ||
      this.completeDirection !== snap.direction ||
      this.completeType !== snap.type ||
      this.completeAccountId !== snap.accountId ||
      this.completeCategoryId !== snap.categoryId
    );
  }

  readonly reviewCanDismiss = async (): Promise<boolean> => {
    if (this.forceDismissReview) {
      this.forceDismissReview = false;
      return true;
    }
    if (!this.isReviewDirty()) return true;
    return this.confirmDiscardReviewChanges();
  };

  openCompleteModal(ev: PendingNotificationEvent): void {
    this.categoryPickerOpen.set(false);
    this.forceDismissReview = false;
    this.completingEvent.set(ev);
    this.completeAmount = ev.detectedAmountMinor
      ? formatCopInputMask(String(ev.detectedAmountMinor / 100).replace('.', ','))
      : '';
    this.completeDescription = ev.redactedSummary;
    this.completeDirection = ev.detectedDirection ?? '';
    this.completeType =
      ev.detectedType ??
      (ev.detectedDirection === 'CREDIT'
        ? 'INCOME'
        : ev.detectedDirection === 'DEBIT'
          ? 'EXPENSE'
          : '');
    this.completeAccountId = ev.suggestedAccountId ?? '';
    this.completeCategoryId = ev.suggestedCategoryId ?? '';
    this.rememberCategoryRule = false;
    this.saveObfuscatedSample = false;
    this.reviewInitialSnapshot = {
      amount: this.completeAmount,
      description: this.completeDescription,
      direction: this.completeDirection,
      type: this.completeType,
      accountId: this.completeAccountId,
      categoryId: this.completeCategoryId,
    };
    this.completeError.set(null);
  }

  async requestCloseReviewModal(): Promise<void> {
    if (this.isReviewDirty()) {
      const shouldDiscard = await this.confirmDiscardReviewChanges();
      if (!shouldDiscard) return;
    }
    this.forceDismissReview = true;
    this.onCloseReviewModal();
  }

  onReviewModalDidDismiss(): void {
    this.forceDismissReview = false;
    this.onCloseReviewModal();
  }

  onCloseReviewModal(): void {
    this.categoryPickerOpen.set(false);
    this.completingEvent.set(null);
    this.reviewInitialSnapshot = null;
    this.completeError.set(null);
    this.openedFromNotification = false;
  }

  navigateFromReviewToTransactions(): void {
    this.forceDismissReview = true;
    this.onCloseReviewModal();
    void this.navCtrl.navigateRoot('/tabs/transactions');
  }

  navigateFromReviewToAccounts(): void {
    this.forceDismissReview = true;
    this.onCloseReviewModal();
    void this.navCtrl.navigateRoot('/tabs/accounts');
  }

  onCompleteTypeChange(): void {
    if (this.completeType === 'INCOME' || this.completeType === 'REFUND') {
      this.completeDirection = 'CREDIT';
    } else if (this.completeType === 'EXPENSE') {
      this.completeDirection = 'DEBIT';
    } else if (this.completeType === 'TRANSFER' && !this.completeDirection) {
      this.completeDirection = this.completingEvent()?.detectedDirection ?? 'CREDIT';
    }

    if (this.completeCategoryId) {
      const allowed = this.categoriesForCompletingEvent();
      if (!allowed.some((c) => c.id === this.completeCategoryId)) {
        this.completeCategoryId = '';
      }
    }
  }

  async submitCompleteEvent(): Promise<void> {
    const ev = this.completingEvent();
    if (!ev || this.savingReview()) return;
    try {
      this.savingReview.set(true);
      this.completeError.set(null);
      const amountMinor = this.reviewAmountMinor();
      if (!amountMinor || amountMinor <= 0) {
        throw new Error('Ingresa un valor válido mayor a cero');
      }
      if (!this.completeDirection || !this.completeType) {
        throw new Error('Selecciona si fue entrada o salida');
      }
      if (!this.completeAccountId) {
        throw new Error('Selecciona una cuenta activa del banco');
      }

      const result = await this.bridge.resolvePendingNotificationEvent({
        id: ev.id,
        amountMinor,
        description: this.completeDescription.trim() || undefined,
        direction: this.completeDirection,
        type: this.completeType,
        accountId: this.completeAccountId,
        categoryId: this.completeCategoryId,
      });

      if (result.status === 'STILL_MISSING_FIELDS') {
        this.completeError.set('Faltan datos obligatorios por completar antes de registrar.');
        return;
      }

      const ruleSuggestion = this.inlineRuleSuggestion();
      if (this.rememberCategoryRule && ruleSuggestion) {
        await this.bridge
          .createClassificationRule({
            pattern: ruleSuggestion.pattern,
            matchType: 'CONTAINS',
            categoryId: ruleSuggestion.categoryId,
            priority: 95,
          })
          .catch(() => undefined);
      }

      if (this.saveObfuscatedSample && this.shouldOfferCalibration(ev)) {
        const classifiedAs =
          this.completeType === 'INCOME' ||
          this.completeType === 'EXPENSE' ||
          this.completeType === 'TRANSFER' ||
          this.completeType === 'REFUND'
            ? this.completeType
            : 'EXPENSE';
        await this.bridge
          .recordPendingCalibrationSample({
            packageName: ev.packageName,
            bankHint: ev.bankCode,
            redactedSummary: ev.redactedSummary,
            classifiedAs,
            postedAtUtcMillis: ev.postedAtUtcMillis,
          })
          .catch(() => undefined);
      }

      const wasFromNotification = this.openedFromNotification;
      this.forceDismissReview = true;
      this.onCloseReviewModal();
      await this.refreshData();

      const toast = await this.toastCtrl.create({
        message: 'Movimiento registrado',
        duration: 3500,
        color: 'success',
        buttons: [
          {
            text: 'Ver movimiento',
            handler: () => {
              void this.navCtrl.navigateRoot('/tabs/transactions');
            },
          },
        ],
      });
      await toast.present();

      if (wasFromNotification && this.totalOpenCount() === 0) {
        await this.navCtrl.navigateBack(this.returnTo());
      }
    } catch (err) {
      this.completeError.set(err instanceof Error ? err.message : 'Error registrando movimiento');
    } finally {
      this.savingReview.set(false);
    }
  }

  async confirmDiscardEvent(ev: PendingNotificationEvent): Promise<void> {
    const alert = await this.alertCtrl.create({
      header: 'Descartar movimiento',
      message: 'Este aviso pendiente se retirará sin modificar tus saldos.',
      buttons: [
        { text: 'Cancelar', role: 'cancel' },
        {
          text: 'Descartar',
          role: 'destructive',
          handler: () => {
            void this.onDismissEvent(ev);
          },
        },
      ],
    });
    await alert.present();
  }

  async onDismissEvent(ev: PendingNotificationEvent): Promise<void> {
    if (this.saveObfuscatedSample && this.shouldOfferCalibration(ev)) {
      await this.bridge
        .recordPendingCalibrationSample({
          packageName: ev.packageName,
          bankHint: ev.bankCode,
          redactedSummary: ev.redactedSummary,
          classifiedAs: 'REJECTED',
          postedAtUtcMillis: ev.postedAtUtcMillis,
        })
        .catch(() => undefined);
    }
    await this.bridge.dismissPendingNotificationEvent(ev.id);
    this.forceDismissReview = true;
    this.onCloseReviewModal();
    await this.refreshData();
  }

  reasonLabel(reason: string): string {
    switch (reason) {
      case 'GOOGLE_WALLET_REVIEW':
        return 'Pago con Google Wallet por confirmar';
      case 'RECEIPT_IMAGE_REVIEW':
        return 'Comprobante en imagen';
      case 'SMS_CONFIRMATION_REQUIRED':
        return 'SMS por confirmar';
      case 'CONFIRMATION_REQUIRED':
        return 'Por confirmar';
      case 'POSSIBLE_TRANSFER':
        return 'Posible transferencia propia';
      case 'MISSING_AMOUNT':
        return 'Falta valor';
      case 'UNVALIDATED_FORMAT':
        return 'Formato pendiente de validación';
      case 'UNMATCHED_FORMAT':
        return 'Formato desconocido';
      case 'ACCOUNT_NOT_MAPPED':
        return 'Cuenta por asignar';
      case 'MULTIPLE_ACCOUNTS':
        return 'Selecciona una cuenta';
      case 'INVALID_AMOUNT':
        return 'Valor ambiguo';
      case 'POSSIBLE_DUPLICATE':
        return 'Posible duplicado';
      case 'PENDING_REVIEW':
        return 'Pendiente de revisión';
      default:
        return reason;
    }
  }

  private async confirmDiscardReviewChanges(): Promise<boolean> {
    return new Promise<boolean>((resolve) => {
      void this.alertCtrl
        .create({
          header: 'Descartar cambios',
          message: 'Tienes cambios sin guardar en este movimiento. ¿Deseas cerrar?',
          buttons: [
            { text: 'Seguir editando', role: 'cancel', handler: () => resolve(false) },
            { text: 'Descartar', role: 'destructive', handler: () => resolve(true) },
          ],
        })
        .then((alert) => alert.present());
    });
  }

  private async tryAutoOpenRequestedEvent(): Promise<void> {
    if (!this.requestedEventId) return;
    const id = this.requestedEventId;
    const match =
      this.pendingEvents().find((e) => e.id === id) ??
      (await this.bridge.getPendingNotificationEventById(id));
    if (!match) return;

    this.requestedEventId = null;
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { pendingEventId: null },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });

    if (this.completingEvent()?.id === match.id) return;
    if (this.completingEvent() && this.isReviewDirty()) {
      const shouldReplace = await this.confirmDiscardReviewChanges();
      if (!shouldReplace) return;
    }
    this.openCompleteModal(match);
  }
}
