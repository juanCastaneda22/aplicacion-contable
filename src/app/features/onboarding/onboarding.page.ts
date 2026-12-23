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
  IonText,
  IonTitle,
  IonToggle,
  IonToolbar,
  NavController,
  ToastController,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import {
  alertCircleOutline,
  bagHandleOutline,
  carOutline,
  cashOutline,
  checkmarkCircleOutline,
  chevronDownOutline,
  chevronUpOutline,
  closeOutline,
  ellipsisHorizontalCircleOutline,
  flashOutline,
  gameControllerOutline,
  giftOutline,
  homeOutline,
  lockClosedOutline,
  medkitOutline,
  notificationsOutline,
  pawOutline,
  pricetagOutline,
  refreshOutline,
  repeatOutline,
  restaurantOutline,
  schoolOutline,
  storefrontOutline,
  trendingUpOutline,
  walletOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import {
  Account,
  BankIntegrationStatus,
  CajaSocialSmsConfig,
  Category,
  PendingNotificationEvent,
  TransactionDirection,
  TransactionType,
} from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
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
  selector: 'app-onboarding',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterLink,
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
    IonToggle,
    IonButton,
    IonIcon,
    IonNote,
    IonText,
    IonModal,
    IonInput,
    IonSelect,
    IonSelectOption,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-buttons slot="start">
          <ion-back-button [defaultHref]="returnTo()"></ion-back-button>
        </ion-buttons>
        <ion-title>Bancos y notificaciones</ion-title>
        <ion-buttons slot="end">
          <ion-button fill="clear" (click)="onRefreshStatus()" aria-label="Actualizar estado">
            <ion-icon slot="icon-only" name="refresh-outline"></ion-icon>
          </ion-button>
        </ion-buttons>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <div class="onboarding-container">
        @if (isSimulated()) {
          <div class="info-banner" data-testid="simulation-banner">
            <ion-icon name="alert-circle-outline"></ion-icon>
            <span>
              Simulación web: sin conexión real con el servicio de notificaciones de Android.
            </span>
          </div>
        }

        @if (permissionWarning()) {
          <ion-card color="warning" class="status-banner" data-testid="revoked-warning">
            <ion-card-content>
              <ion-icon name="alert-circle-outline"></ion-icon>
              <span>
                El acceso a notificaciones fue revocado. La captura automática está deshabilitada,
                pero puedes continuar en modo manual.
              </span>
            </ion-card-content>
          </ion-card>
        }

        <!-- Single compact service status card -->
        <ion-card class="status-card">
          <ion-card-content class="compact-status">
            <div class="status-left">
              <span class="status-dot" [class.ok]="accessStatus().granted && accessStatus().connected" [class.warn]="accessStatus().granted && !accessStatus().connected"></span>
              <div>
                <strong data-testid="service-status-badge">{{ statusBadgeLabel() }}</strong>
                <p class="status-desc" data-testid="capture-status-note">{{ captureStatusLabel() }}</p>
              </div>
            </div>
            @if (!isSimulated() && accessStatus().postNotificationsGranted === false) {
              <ion-button
                size="small"
                fill="outline"
                (click)="onRequestPostNotifications()"
                data-testid="request-post-notif-btn"
              >
                Permitir
              </ion-button>
            }
          </ion-card-content>
        </ion-card>

        @if (pendingEvents().length > 0) {
          <ion-card class="context-card" data-testid="pending-events-inbox">
            <ion-card-content class="ion-no-padding">
              <div class="card-head-pad">
                <strong>Pendientes por revisar ({{ pendingEvents().length }})</strong>
              </div>
              <ion-list lines="full">
                @for (ev of pendingEvents(); track ev.id) {
                  <ion-item button (click)="openCompleteModal(ev)" [detail]="false">
                    <div class="bank-avatar sm" [attr.data-bank]="ev.bankCode" slot="start">
                      {{ bankShortCode(ev.bankCode) }}
                    </div>
                    <ion-label>
                      <h3>{{ ev.redactedSummary }}</h3>
                      <p>{{ ev.bankName }} · {{ reasonLabel(ev.reason) }}</p>
                      <ion-note class="tabular-nums">
                        {{ formatBogotaDateTime(ev.postedAtUtcMillis) }}
                        @if (ev.detectedAmountMinor) {
                          · {{ formatCopMinor(ev.detectedAmountMinor) }}
                        }
                      </ion-note>
                    </ion-label>
                    <ion-button slot="end" size="small" fill="outline" (click)="$event.stopPropagation(); openCompleteModal(ev)">
                      Revisar
                    </ion-button>
                  </ion-item>
                }
              </ion-list>
            </ion-card-content>
          </ion-card>
        }

        @if (missingAccountsBanks().length > 0) {
          <ion-card class="context-card" data-testid="missing-accounts-card">
            <ion-card-content class="context-row">
              <div class="context-text">
                <strong>Faltan cuentas por crear</strong>
                <p>
                  Crea al menos una cuenta para {{ missingAccountsLabel() }}.
                </p>
              </div>
              <ion-button size="small" fill="outline" routerLink="/tabs/accounts">
                Crear
              </ion-button>
            </ion-card-content>
          </ion-card>
        }

        @if (pendingTransactionsCount() > 0) {
          <ion-card class="context-card" data-testid="pending-review-card">
            <ion-card-content class="context-row">
              <div class="context-text">
                <strong>{{ pendingTransactionsCount() }} movimiento(s) por confirmar</strong>
                <p>Revisa los movimientos pendientes en la lista común.</p>
              </div>
              <ion-button
                size="small"
                color="warning"
                routerLink="/tabs/transactions"
                [queryParams]="{ status: 'PENDING', resetFilters: '1' }"
              >
                Revisar
              </ion-button>
            </ion-card-content>
          </ion-card>
        }

        <!-- Banks list with toggles (max 2 lines per bank) -->
        <div class="grouped-card">
          <ion-list lines="full">
            @for (bank of banks(); track bank.code) {
              <ion-item>
                <div class="bank-avatar" [attr.data-bank]="bank.code" slot="start">
                  {{ bankShortCode(bank.code) }}
                </div>
                <ion-label>
                  <h2>{{ bank.name }}</h2>
                  <p class="bank-status-line">
                    @if (!bank.enabled) {
                      <span>Desactivada</span>
                    } @else if (pendingCountForBank(bank.code) > 0) {
                      <span class="pill-badge warning tabular-nums">
                        Activa · {{ pendingCountForBank(bank.code) }} por completar
                      </span>
                    } @else if (bank.rulesValidated) {
                      <span class="pill-badge income">Activa</span>
                    } @else {
                      <span class="pill-badge warning">Pendiente de validación de formato</span>
                    }
                  </p>
                </ion-label>
                <ion-toggle
                  slot="end"
                  [attr.data-testid]="'bank-checkbox-' + bank.code"
                  [checked]="bank.enabled"
                  (ionChange)="onCheckboxChange(bank, $event.detail.checked)"
                ></ion-toggle>
              </ion-item>
            }
          </ion-list>
        </div>

        <!-- Caja Social SMS channel configuration (disabled by default) -->
        <ion-card class="context-card" data-testid="caja-social-sms-card">
          <ion-card-content>
            <div class="status-row">
              <div>
                <strong>Detectar avisos de Mensajes (Caja Social)</strong>
                <p class="sms-hint">
                  Lee únicamente avisos bancarios de remitentes permitidos. No se accede al historial.
                </p>
                <span class="pill-badge warning" style="margin-top: 6px;">Falta validar el formato</span>
              </div>
              <ion-toggle
                [checked]="smsEnabled"
                (ionChange)="onSmsToggle($event.detail.checked)"
                data-testid="caja-social-sms-toggle"
              ></ion-toggle>
            </div>
            @if (smsEnabled) {
              <div class="sms-fields">
                <ion-item>
                  <ion-select
                    label="App de mensajería"
                    labelPlacement="stacked"
                    okText="Aceptar"
                    cancelText="Cancelar"
                    [(ngModel)]="smsPackage"
                    placeholder="Selecciona la app"
                  >
                    @for (app of smsAvailableApps(); track app.packageName) {
                      <ion-select-option [value]="app.packageName">
                        {{ smsAppLabel(app.packageName) }}
                      </ion-select-option>
                    }
                  </ion-select>
                </ion-item>
                <ion-item>
                  <ion-input
                    label="Remitentes permitidos (separados por coma)"
                    labelPlacement="stacked"
                    placeholder="Ej. código corto oficial validado"
                    [(ngModel)]="smsSendersInput"
                  ></ion-input>
                </ion-item>
                <ion-button
                  size="small"
                  expand="block"
                  class="ion-margin-top"
                  [disabled]="savingSms()"
                  (click)="saveSmsConfig()"
                >
                  Guardar canal de Mensajes
                </ion-button>
                @if (isSmsDirty()) {
                  <p class="unsaved-hint">Tienes cambios sin guardar en el canal de Mensajes.</p>
                }
              </div>
            }
          </ion-card-content>
        </ion-card>

        <!-- Collapsible diagnostics detail -->
        <ion-card class="context-card">
          <ion-card-content>
            <button type="button" class="diag-toggle" (click)="showDiagnostics.set(!showDiagnostics())">
              <span>Diagnóstico técnico</span>
              <ion-icon [name]="showDiagnostics() ? 'chevron-up-outline' : 'chevron-down-outline'"></ion-icon>
            </button>
            @if (showDiagnostics()) {
              <ion-list lines="full">
                @for (bank of banks(); track bank.code) {
                  <ion-item>
                    <ion-label>
                      <h3>{{ bank.name }}</h3>
                      <p class="tabular-nums">
                        Procesados: {{ bank.processedCount ?? 0 }} · Pendientes históricos: {{ bank.pendingCount ?? 0 }}
                      </p>
                      @if (bank.lastReason) {
                        <ion-note>Último motivo: {{ reasonLabel(bank.lastReason) }}</ion-note>
                      }
                    </ion-label>
                  </ion-item>
                }
              </ion-list>
            }
          </ion-card-content>
        </ion-card>

        <div class="privacy-notice">
          <ion-icon name="lock-closed-outline"></ion-icon>
          <ion-text color="medium">
            <p>Tus datos permanecen en tu dispositivo. No solicitamos credenciales bancarias.</p>
          </ion-text>
        </div>

        @if (accessStatus().granted) {
          <ion-button
            expand="block"
            color="primary"
            (click)="onNavigateExit()"
            data-testid="go-dashboard-btn"
          >
            {{ exitButtonLabel() }}
          </ion-button>
          <ion-button
            expand="block"
            fill="outline"
            color="medium"
            class="ion-margin-top"
            (click)="onEnableNotifications()"
          >
            Ajustes de notificaciones
          </ion-button>
        } @else {
          <ion-button
            expand="block"
            color="primary"
            (click)="onEnableNotifications()"
            data-testid="enable-notifications-btn"
          >
            Habilitar acceso a notificaciones
          </ion-button>
          <ion-button
            expand="block"
            fill="outline"
            color="medium"
            class="ion-margin-top"
            (click)="onNavigateExit()"
            data-testid="manual-mode-btn"
          >
            {{ manualExitButtonLabel() }}
          </ion-button>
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
                <!-- Context card with bank avatar -->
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

                @if (ev.isPossibleSelfTransfer) {
                  <ion-card color="warning" class="status-banner">
                    <ion-card-content>
                      <span>Posible transferencia entre tus cuentas propias. Verifica el tipo antes de aceptar.</span>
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

                <!-- Quick chips for top 3 categories -->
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

                @if (completeError()) {
                  <p class="error-text">{{ completeError() }}</p>
                }
              }
            </ion-content>
            @if (ev.status === 'PENDING') {
              <ion-footer class="ion-padding review-footer">
                <ion-button
                  expand="block"
                  color="primary"
                  [disabled]="savingReview() || !canConfirmReview()"
                  (click)="submitCompleteEvent()"
                  data-testid="confirm-review-btn"
                >
                  {{ confirmButtonLabel() }}
                </ion-button>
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
      .onboarding-container {
        max-width: 560px;
        margin: 0 auto;
        padding-bottom: 24px;
      }
      .status-banner ion-card-content {
        display: flex;
        align-items: flex-start;
        gap: 8px;
        font-size: 13px;
      }
      .status-card,
      .context-card {
        margin: 0 0 12px;
      }
      .compact-status {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 10px;
      }
      .status-left {
        display: flex;
        align-items: center;
        gap: 10px;
      }
      .status-dot {
        width: 10px;
        height: 10px;
        border-radius: 50%;
        background: var(--app-text-secondary);
        flex-shrink: 0;
      }
      .status-dot.ok {
        background: var(--app-income);
      }
      .status-dot.warn {
        background: var(--app-warning);
      }
      .status-desc {
        margin: 2px 0 0;
        font-size: 12px;
        color: var(--app-text-secondary);
      }
      .card-head-pad {
        padding: 14px 16px 6px;
        font-size: 14px;
      }
      .status-row {
        display: flex;
        align-items: center;
        justify-content: space-between;
        font-weight: 600;
        gap: 10px;
      }
      .context-row {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
      }
      .context-text p,
      .sms-hint {
        margin: 4px 0 0;
        font-size: 12px;
        color: var(--app-text-secondary);
        font-weight: 400;
      }
      .sms-fields {
        margin-top: 10px;
      }
      .bank-status-line {
        margin-top: 4px;
      }
      .diag-toggle {
        width: 100%;
        display: flex;
        align-items: center;
        justify-content: space-between;
        background: transparent;
        border: 0;
        padding: 4px 0;
        font-size: 14px;
        font-weight: 600;
        color: var(--ion-text-color);
      }
      .privacy-notice {
        display: flex;
        align-items: center;
        gap: 10px;
        margin: 12px 4px 20px;
        font-size: 13px;
      }
      .privacy-notice ion-icon {
        font-size: 20px;
        flex-shrink: 0;
        color: var(--ion-color-primary);
      }
      .privacy-notice p {
        margin: 0;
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
      .unsaved-hint {
        margin: 8px 4px 0;
        font-size: 12px;
        color: var(--app-warning);
      }
    `,
  ],
})
export class OnboardingPage implements OnInit, OnDestroy {
  private readonly financeBridge = inject(FinanceBridgeService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly navCtrl = inject(NavController);
  private readonly alertCtrl = inject(AlertController);
  private readonly toastCtrl = inject(ToastController);

  private sub?: Subscription;
  private routeSub?: Subscription;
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
  private smsInitialSnapshot = {
    enabled: false,
    smsPackage: '',
    sendersInput: '',
  };

  private readonly visibilityHandler = () => {
    if (typeof document !== 'undefined' && document.visibilityState === 'visible') {
      void this.refreshAll();
    }
  };

  readonly returnTo = signal<string>('/tabs/dashboard');
  readonly exitButtonLabel = computed(() =>
    this.returnTo() === '/tabs/settings' ? 'Volver a Más' : 'Ir al resumen',
  );
  readonly manualExitButtonLabel = computed(() =>
    this.returnTo() === '/tabs/settings' ? 'Volver a Más' : 'Continuar en modo manual',
  );
  readonly banks = computed(() => this.financeBridge.integrationStatus().banks);
  readonly accessStatus = this.financeBridge.accessStatus;
  readonly permissionWarning = this.financeBridge.permissionWarning;
  readonly accounts = signal<Account[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly pendingTransactionsCount = signal<number>(0);
  readonly pendingEvents = signal<PendingNotificationEvent[]>([]);
  readonly completingEvent = signal<PendingNotificationEvent | null>(null);
  readonly completeError = signal<string | null>(null);
  readonly savingReview = signal<boolean>(false);
  readonly savingSms = signal<boolean>(false);
  readonly showDiagnostics = signal<boolean>(false);
  readonly smsAvailableApps = signal<CajaSocialSmsConfig['availableApps']>([]);
  readonly categoryPickerOpen = signal<boolean>(false);

  smsEnabled = false;
  smsPackage = '';
  smsSendersInput = '';

  completeAmount = '';
  completeDescription = '';
  completeDirection: TransactionDirection | '' = '';
  completeType: TransactionType | '' = '';
  completeAccountId = '';
  completeCategoryId = '';

  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDateTime = formatBogotaDateTime;
  readonly formatAccountLabel = formatAccountLabel;
  readonly bankShortCode = bankShortCode;

  readonly isSimulated = computed(
    () => Boolean(this.accessStatus().isSimulated || this.financeBridge.integrationStatus().isSimulated),
  );

  readonly captureReady = computed(() => {
    const status = this.accessStatus();
    if (!status.granted || !status.connected || this.isSimulated()) return false;
    return this.banks().some((b) => b.enabled && b.packageVerified && Boolean(b.rulesValidated));
  });

  readonly missingAccountsBanks = computed(() => {
    const activeBankCodes = new Set(this.accounts().map((a) => a.bankCode));
    return this.banks().filter((b) => b.enabled && !activeBankCodes.has(b.code));
  });

  readonly missingAccountsLabel = computed(() =>
    this.missingAccountsBanks()
      .map((b) => b.name)
      .join(', '),
  );

  readonly statusBadgeLabel = computed(() => {
    const status = this.accessStatus();
    if (this.isSimulated()) return 'Simulación web';
    if (status.granted && status.connected) return 'Conectado';
    if (status.granted) return 'Reconectando';
    return 'Sin permiso de notificaciones';
  });

  readonly captureStatusLabel = computed(() => {
    if (this.isSimulated()) return 'Sin servicio Android conectado';
    if (this.captureReady()) return 'Captura lista para formatos validados';
    return 'Sugerencias asistidas · Formatos por validar';
  });

  readonly accountsForCompletingBank = computed(() => {
    const ev = this.completingEvent();
    if (!ev) return [];
    return this.accounts().filter((a) => a.bankCode === ev.bankCode && !a.archived);
  });

  constructor() {
    addIcons({
      notificationsOutline,
      lockClosedOutline,
      alertCircleOutline,
      checkmarkCircleOutline,
      refreshOutline,
      chevronDownOutline,
      chevronUpOutline,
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
    await this.financeBridge.initialize();
    this.sub = this.financeBridge.transactionsChanged$.subscribe(() => void this.refreshAll());
    this.routeSub = this.route.queryParamMap.subscribe((params) => {
      const rawReturnTo = params.get('returnTo');
      if (rawReturnTo && rawReturnTo.startsWith('/') && !rawReturnTo.startsWith('//')) {
        this.returnTo.set(rawReturnTo);
      }
      const targetId = params.get('pendingEventId');
      if (targetId) {
        this.requestedEventId = targetId;
        this.openedFromNotification = true;
        void this.tryAutoOpenRequestedEvent();
      }
    });
    await this.refreshContextData();
    await this.loadSmsConfig();
    if (typeof document !== 'undefined') {
      document.addEventListener('visibilitychange', this.visibilityHandler);
    }
  }

  ionViewWillLeave(): void {
    this.openedFromNotification = false;
  }

  ngOnDestroy(): void {
    this.openedFromNotification = false;
    this.sub?.unsubscribe();
    this.routeSub?.unsubscribe();
    if (typeof document !== 'undefined') {
      document.removeEventListener('visibilitychange', this.visibilityHandler);
    }
  }

  onNavigateExit(): void {
    this.openedFromNotification = false;
    void this.navCtrl.navigateBack(this.returnTo());
  }

  pendingCountForBank(code: BankIntegrationStatus['code']): number {
    return this.pendingEvents().filter((e) => e.bankCode === code).length;
  }

  async onRefreshStatus(): Promise<void> {
    await this.refreshAll();
  }

  async onCheckboxChange(bank: BankIntegrationStatus, checked: boolean): Promise<void> {
    if (checked === bank.enabled) return;
    await this.financeBridge.toggleBank(bank);
  }

  async onSmsToggle(checked: boolean): Promise<void> {
    this.smsEnabled = checked;
    if (!checked) {
      await this.saveSmsConfig();
    }
  }

  isSmsDirty(): boolean {
    return (
      this.smsEnabled !== this.smsInitialSnapshot.enabled ||
      this.smsPackage !== this.smsInitialSnapshot.smsPackage ||
      this.smsSendersInput.trim() !== this.smsInitialSnapshot.sendersInput
    );
  }

  async saveSmsConfig(): Promise<void> {
    if (this.savingSms()) return;
    try {
      this.savingSms.set(true);
      const senders = this.smsSendersInput
        .split(',')
        .map((s) => s.trim())
        .filter((s) => s.length > 0);
      const saved = await this.financeBridge.setCajaSocialSmsConfig({
        enabled: this.smsEnabled,
        smsPackage: this.smsPackage,
        senders,
      });
      this.smsEnabled = saved.enabled;
      this.smsPackage = saved.smsPackage;
      this.smsSendersInput = saved.senders.join(', ');
      this.smsInitialSnapshot = {
        enabled: saved.enabled,
        smsPackage: saved.smsPackage,
        sendersInput: this.smsSendersInput.trim(),
      };
      const toast = await this.toastCtrl.create({
        message: saved.enabled ? 'Canal de Mensajes guardado' : 'Canal de Mensajes desactivado',
        duration: 2200,
        color: 'success',
      });
      await toast.present();
    } catch (err) {
      const toast = await this.toastCtrl.create({
        message: err instanceof Error ? err.message : 'Error guardando configuración de Mensajes',
        duration: 3000,
        color: 'danger',
      });
      await toast.present();
    } finally {
      this.savingSms.set(false);
    }
  }

  async onEnableNotifications(): Promise<void> {
    await this.financeBridge.openNotificationSettings();
  }

  async onRequestPostNotifications(): Promise<void> {
    await this.financeBridge.requestPostNotificationsPermission();
  }

  onReviewAmountInput(value: string): void {
    this.completeAmount = formatCopInputMask(value ?? '');
  }

  smsAppLabel(pkg: string): string {
    switch (pkg) {
      case 'com.google.android.apps.messaging':
        return 'Mensajes de Google';
      case 'com.samsung.android.messaging':
        return 'Mensajes de Samsung';
      default:
        return pkg;
    }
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

      const result = await this.financeBridge.resolvePendingNotificationEvent({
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

      const wasFromNotification = this.openedFromNotification;
      this.forceDismissReview = true;
      this.onCloseReviewModal();
      await this.refreshAll();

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

      if (
        wasFromNotification &&
        this.pendingEvents().length === 0 &&
        this.pendingTransactionsCount() === 0 &&
        this.missingAccountsBanks().length === 0
      ) {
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
    await this.financeBridge.dismissPendingNotificationEvent(ev.id);
    this.forceDismissReview = true;
    this.onCloseReviewModal();
    await this.refreshAll();
  }

  reasonLabel(reason: string): string {
    switch (reason) {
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

  private async loadSmsConfig(): Promise<void> {
    const cfg = await this.financeBridge.getCajaSocialSmsConfig();
    this.smsEnabled = cfg.enabled;
    this.smsPackage = cfg.smsPackage;
    this.smsSendersInput = cfg.senders.join(', ');
    this.smsInitialSnapshot = {
      enabled: cfg.enabled,
      smsPackage: cfg.smsPackage,
      sendersInput: this.smsSendersInput.trim(),
    };
    this.smsAvailableApps.set(cfg.availableApps);
  }

  private async refreshAll(): Promise<void> {
    await this.financeBridge.refreshStatus();
    await this.refreshContextData();
  }

  private async refreshContextData(): Promise<void> {
    const [accounts, categories, pendingTxs, pendingEvents] = await Promise.all([
      this.financeBridge.getAccounts(false),
      this.financeBridge.getCategories(),
      this.financeBridge.getTransactions({ status: 'PENDING' }),
      this.financeBridge.getPendingNotificationEvents(),
    ]);
    this.accounts.set(accounts);
    this.categories.set(categories);
    this.pendingTransactionsCount.set(pendingTxs.length);
    this.pendingEvents.set(pendingEvents);
    await this.tryAutoOpenRequestedEvent();
  }

  private async tryAutoOpenRequestedEvent(): Promise<void> {
    if (!this.requestedEventId) return;
    const id = this.requestedEventId;
    const match =
      this.pendingEvents().find((e) => e.id === id) ??
      (await this.financeBridge.getPendingNotificationEventById(id));
    if (!match) return;

    this.requestedEventId = null;
    this.stripPendingEventIdFromUrl();

    if (this.completingEvent()?.id === match.id) {
      return;
    }
    if (this.completingEvent() && this.isReviewDirty()) {
      const shouldReplace = await this.confirmDiscardReviewChanges();
      if (!shouldReplace) return;
    }
    this.openCompleteModal(match);
  }

  private stripPendingEventIdFromUrl(): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { pendingEventId: null },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }
}
