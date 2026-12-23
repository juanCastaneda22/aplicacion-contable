import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import {
  IonBackButton,
  IonBadge,
  IonButton,
  IonButtons,
  IonCard,
  IonCardContent,
  IonCheckbox,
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
  IonText,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import {
  alertCircleOutline,
  checkmarkCircleOutline,
  lockClosedOutline,
  notificationsOutline,
  refreshOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import {
  Account,
  BankIntegrationStatus,
  Category,
  PendingNotificationEvent,
  TransactionDirection,
} from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { formatBogotaDateTime, formatCopMinor, parseCopToMinor } from '../../shared/utils/format.utils';

@Component({
  selector: 'app-onboarding',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterLink,
    IonHeader,
    IonToolbar,
    IonButtons,
    IonBackButton,
    IonTitle,
    IonContent,
    IonCard,
    IonCardContent,
    IonList,
    IonItem,
    IonLabel,
    IonCheckbox,
    IonBadge,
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
          <ion-back-button defaultHref="/tabs/dashboard"></ion-back-button>
        </ion-buttons>
        <ion-title>Configuración inicial</ion-title>
        <ion-buttons slot="end">
          <ion-button fill="clear" (click)="onRefreshStatus()" aria-label="Actualizar estado">
            <ion-icon slot="icon-only" name="refresh-outline"></ion-icon>
          </ion-button>
        </ion-buttons>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <div class="onboarding-container">
        <div class="hero">
          <ion-icon name="notifications-outline" class="hero-icon"></ion-icon>
          <h1>Registro automático</h1>
          <p>
            Autoriza el acceso a las notificaciones para registrar tus movimientos bancarios.
          </p>
        </div>

        @if (isSimulated()) {
          <ion-card color="light" class="status-banner" data-testid="simulation-banner">
            <ion-card-content>
              <ion-icon name="alert-circle-outline"></ion-icon>
              <span>
                Modo simulación web: no hay conexión real con el servicio de notificaciones de Android.
              </span>
            </ion-card-content>
          </ion-card>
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

        <ion-card class="status-card">
          <ion-card-content>
            <div class="status-row">
              <span>Estado del servicio</span>
              <ion-badge [color]="statusBadgeColor()" data-testid="service-status-badge">
                {{ statusBadgeLabel() }}
              </ion-badge>
            </div>
            <div class="status-subrow">
              <span>Estado de captura</span>
              <ion-note [color]="captureReady() ? 'success' : 'warning'" data-testid="capture-status-note">
                {{ captureStatusLabel() }}
              </ion-note>
            </div>
            @if (!isSimulated() && accessStatus().postNotificationsGranted === false) {
              <div class="status-subrow">
                <span>Notificaciones rápidas</span>
                <ion-button
                  size="small"
                  fill="outline"
                  (click)="onRequestPostNotifications()"
                  data-testid="request-post-notif-btn"
                >
                  Permitir
                </ion-button>
              </div>
            }
          </ion-card-content>
        </ion-card>

        @if (pendingEvents().length > 0) {
          <ion-card class="context-card" data-testid="pending-events-inbox">
            <ion-card-content>
              <strong>Eventos pendientes por completar ({{ pendingEvents().length }})</strong>
              <ion-list lines="full">
                @for (ev of pendingEvents(); track ev.id) {
                  <ion-item>
                    <ion-label>
                      <h3>{{ ev.bankName }} · {{ reasonLabel(ev.reason) }}</h3>
                      <p>{{ ev.redactedSummary }}</p>
                      <ion-note>
                        {{ formatBogotaDateTime(ev.postedAtUtcMillis) }}
                        @if (ev.detectedAmountMinor) {
                          · {{ formatCopMinor(ev.detectedAmountMinor) }}
                        }
                      </ion-note>
                    </ion-label>
                    <div slot="end" class="pending-actions">
                      <ion-button size="small" (click)="openCompleteModal(ev)">Completar</ion-button>
                      <ion-button size="small" fill="clear" color="medium" (click)="onDismissEvent(ev)">
                        Descartar
                      </ion-button>
                    </div>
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
                  Crea al menos una cuenta para {{ missingAccountsLabel() }} para asociar movimientos automáticamente.
                </p>
              </div>
              <ion-button size="small" fill="outline" routerLink="/tabs/accounts">
                Crear cuenta
              </ion-button>
            </ion-card-content>
          </ion-card>
        }

        @if (pendingTransactionsCount() > 0) {
          <ion-card class="context-card" data-testid="pending-review-card">
            <ion-card-content class="context-row">
              <div class="context-text">
                <strong>{{ pendingTransactionsCount() }} movimiento(s) pendiente(s)</strong>
                <p>Revisa y confirma los movimientos pendientes para que afecten tus saldos.</p>
              </div>
              <ion-button size="small" color="warning" routerLink="/tabs/transactions">
                Revisar pendientes
              </ion-button>
            </ion-card-content>
          </ion-card>
        }

        <ion-list lines="full" class="bank-list">
          @for (bank of banks(); track bank.code) {
            <ion-item>
              <div class="bank-avatar" [attr.data-bank]="bank.code" slot="start">
                {{ bankInitials(bank.code) }}
              </div>
              <ion-label>
                <h2>{{ bank.name }}</h2>
                <p>
                  @if (bank.enabled) {
                    Captura seleccionada
                  } @else {
                    Desactivada
                  }
                  @if (!isSimulated() && bank.packageVerified) {
                    · {{ bank.packageInstalled ? 'App instalada' : 'App no instalada' }}
                  }
                </p>
                @if (bank.rulesValidated) {
                  <ion-note color="success">Formatos validados · Listo para captura</ion-note>
                } @else {
                  <ion-note color="warning">Pendiente de validación de formato</ion-note>
                }
                @if ((bank.pendingCount ?? 0) > 0 || bank.lastReason) {
                  <p class="diag-note">
                    @if ((bank.pendingCount ?? 0) > 0) {
                      Pendientes detectados: {{ bank.pendingCount }}
                    }
                    @if (bank.lastReason) {
                      · {{ reasonLabel(bank.lastReason) }}
                    }
                  </p>
                }
              </ion-label>
              <ion-checkbox
                slot="end"
                [attr.data-testid]="'bank-checkbox-' + bank.code"
                [checked]="bank.enabled"
                (ionChange)="onCheckboxChange(bank, $event.detail.checked)"
              ></ion-checkbox>
            </ion-item>
          }
        </ion-list>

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
            routerLink="/tabs/dashboard"
            data-testid="go-dashboard-btn"
          >
            Ir al resumen
          </ion-button>

          <ion-button
            expand="block"
            fill="outline"
            color="medium"
            class="ion-margin-top"
            (click)="onEnableNotifications()"
            data-testid="enable-notifications-btn"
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
            routerLink="/tabs/dashboard"
            data-testid="manual-mode-btn"
          >
            Continuar en modo manual
          </ion-button>
        }
      </div>

      <ion-modal [isOpen]="completingEvent() !== null" (didDismiss)="completingEvent.set(null)">
        <ng-template>
          <ion-header>
            <ion-toolbar>
              <ion-title>Completar movimiento</ion-title>
              <ion-buttons slot="end">
                <ion-button (click)="completingEvent.set(null)">Cerrar</ion-button>
              </ion-buttons>
            </ion-toolbar>
          </ion-header>
          @if (completingEvent(); as ev) {
            <ion-content class="ion-padding">
              <p><strong>{{ ev.bankName }}</strong> · {{ ev.redactedSummary }}</p>
              @if (ev.missingFields.includes('AMOUNT')) {
                <ion-item>
                  <ion-input
                    label="Valor en COP"
                    labelPlacement="stacked"
                    type="text"
                    inputmode="decimal"
                    placeholder="Ej. 50000"
                    [(ngModel)]="completeAmount"
                  ></ion-input>
                </ion-item>
              }
              @if (ev.missingFields.includes('DIRECTION')) {
                <ion-item>
                  <ion-select label="Tipo de movimiento" labelPlacement="stacked" [(ngModel)]="completeDirection">
                    <ion-select-option value="DEBIT">Salida / Gasto</ion-select-option>
                    <ion-select-option value="CREDIT">Entrada / Ingreso</ion-select-option>
                  </ion-select>
                </ion-item>
              }
              @if (ev.missingFields.includes('ACCOUNT')) {
                <ion-item>
                  <ion-select label="Cuenta" labelPlacement="stacked" [(ngModel)]="completeAccountId">
                    @for (acc of accountsForCompletingBank(); track acc.id) {
                      <ion-select-option [value]="acc.id">{{ acc.name }}</ion-select-option>
                    }
                  </ion-select>
                </ion-item>
              }
              <ion-item>
                <ion-select label="Categoría" labelPlacement="stacked" [(ngModel)]="completeCategoryId">
                  <ion-select-option [value]="''">Sin categoría</ion-select-option>
                  @for (cat of categoriesForCompletingEvent(); track cat.id) {
                    <ion-select-option [value]="cat.id">{{ cat.name }}</ion-select-option>
                  }
                </ion-select>
              </ion-item>
              @if (completeError()) {
                <p class="error-text">{{ completeError() }}</p>
              }
              <ion-button expand="block" class="ion-margin-top" (click)="submitCompleteEvent()">
                Registrar movimiento
              </ion-button>
            </ion-content>
          }
        </ng-template>
      </ion-modal>
    </ion-content>
  `,
  styles: [
    `
      .onboarding-container {
        max-width: 520px;
        margin: 0 auto;
        padding-bottom: 24px;
      }

      .hero {
        text-align: center;
        padding: 16px 8px 12px;
      }

      .hero-icon {
        font-size: 40px;
        color: var(--ion-color-primary);
      }

      .hero h1 {
        margin: 8px 0 6px;
        font-size: 1.5rem;
        font-weight: 700;
      }

      .hero p {
        margin: 0;
        color: var(--ion-color-medium-shade);
        line-height: 1.4;
      }

      .status-banner ion-card-content {
        display: flex;
        align-items: flex-start;
        gap: 8px;
        font-size: 0.9rem;
      }

      .status-card,
      .context-card {
        margin: 12px 0;
      }

      .status-row {
        display: flex;
        align-items: center;
        justify-content: space-between;
        font-weight: 600;
      }

      .status-subrow {
        display: flex;
        align-items: center;
        justify-content: space-between;
        margin-top: 8px;
        font-size: 0.85rem;
        gap: 8px;
      }

      .context-row {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
      }

      .context-text p {
        margin: 4px 0 0;
        font-size: 0.85rem;
        color: var(--ion-color-medium-shade);
      }

      .bank-list {
        border-radius: 12px;
        overflow: hidden;
        margin-bottom: 16px;
      }

      .diag-note {
        margin-top: 2px;
        font-size: 0.78rem;
        color: var(--ion-color-medium);
      }

      .bank-avatar {
        width: 40px;
        height: 40px;
        border-radius: 10px;
        display: flex;
        align-items: center;
        justify-content: center;
        font-weight: 700;
        font-size: 0.85rem;
        color: #ffffff;
        background: var(--ion-color-primary);
      }

      .bank-avatar[data-bank='NEQUI'] {
        background: #db2777;
      }

      .bank-avatar[data-bank='NU'] {
        background: #7c3aed;
      }

      .bank-avatar[data-bank='CAJA_SOCIAL'] {
        background: #1d4ed8;
      }

      .privacy-notice {
        display: flex;
        align-items: center;
        gap: 10px;
        margin: 12px 4px 20px;
        font-size: 0.9rem;
      }

      .privacy-notice ion-icon {
        font-size: 20px;
        flex-shrink: 0;
        color: var(--ion-color-primary);
      }

      .privacy-notice p {
        margin: 0;
      }

      .pending-actions {
        display: flex;
        flex-direction: column;
        gap: 4px;
      }

      .error-text {
        color: var(--ion-color-danger);
        margin: 12px 4px 0;
        font-size: 0.9rem;
      }
    `,
  ],
})
export class OnboardingPage implements OnInit, OnDestroy {
  private readonly financeBridge = inject(FinanceBridgeService);
  private readonly route = inject(ActivatedRoute);
  private sub?: Subscription;
  private routeSub?: Subscription;
  private requestedEventId: string | null = null;
  private readonly visibilityHandler = () => {
    if (typeof document !== 'undefined' && document.visibilityState === 'visible') {
      void this.refreshAll();
    }
  };

  readonly banks = computed(() => this.financeBridge.integrationStatus().banks);
  readonly accessStatus = this.financeBridge.accessStatus;
  readonly permissionWarning = this.financeBridge.permissionWarning;
  readonly accounts = signal<Account[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly pendingTransactionsCount = signal<number>(0);
  readonly pendingEvents = signal<PendingNotificationEvent[]>([]);
  readonly completingEvent = signal<PendingNotificationEvent | null>(null);
  readonly completeError = signal<string | null>(null);

  completeAmount = '';
  completeDirection: TransactionDirection | '' = '';
  completeAccountId = '';
  completeCategoryId = '';

  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDateTime = formatBogotaDateTime;

  readonly accountsForCompletingBank = computed(() => {
    const ev = this.completingEvent();
    if (!ev) return [];
    const matching = this.accounts().filter((a) => a.bankCode === ev.bankCode);
    return matching.length > 0 ? matching : this.accounts();
  });

  categoriesForCompletingEvent(): Category[] {
    const dir = this.completeDirection || this.completingEvent()?.detectedDirection;
    if (dir === 'CREDIT') {
      return this.categories().filter((c) => c.type === 'INCOME');
    }
    if (dir === 'DEBIT') {
      return this.categories().filter((c) => c.type === 'EXPENSE');
    }
    return this.categories();
  }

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

  readonly statusBadgeColor = computed(() => {
    const status = this.accessStatus();
    if (status.granted && status.connected) return 'success';
    if (status.granted) return 'warning';
    return 'medium';
  });

  readonly statusBadgeLabel = computed(() => {
    const status = this.accessStatus();
    if (this.isSimulated()) return 'Simulación web';
    if (status.granted && status.connected) return 'Conectado';
    if (status.granted) return 'Permiso concedido · Reconectando';
    return 'Sin permiso';
  });

  readonly captureStatusLabel = computed(() => {
    if (this.isSimulated()) return 'Sin conexión Android';
    const status = this.accessStatus();
    if (!status.granted) return 'Inactiva (sin permiso)';
    if (!status.connected) return 'Esperando conexión del servicio';
    if (this.captureReady()) return 'Captura automática activa';
    return 'Permiso concedido · Pendiente de formatos validados';
  });

  constructor() {
    addIcons({
      notificationsOutline,
      lockClosedOutline,
      alertCircleOutline,
      checkmarkCircleOutline,
      refreshOutline,
    });
  }

  async ngOnInit(): Promise<void> {
    await this.financeBridge.initialize();
    this.sub = this.financeBridge.transactionsChanged$.subscribe(() => void this.refreshAll());
    this.routeSub = this.route.queryParamMap.subscribe((params) => {
      const targetId = params.get('pendingEventId');
      if (targetId) {
        this.requestedEventId = targetId;
        this.tryAutoOpenRequestedEvent();
      }
    });
    await this.refreshContextData();
    if (typeof document !== 'undefined') {
      document.addEventListener('visibilitychange', this.visibilityHandler);
    }
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
    this.routeSub?.unsubscribe();
    if (typeof document !== 'undefined') {
      document.removeEventListener('visibilitychange', this.visibilityHandler);
    }
  }

  async onRefreshStatus(): Promise<void> {
    await this.refreshAll();
  }

  async onCheckboxChange(bank: BankIntegrationStatus, checked: boolean): Promise<void> {
    if (checked === bank.enabled) return;
    await this.financeBridge.toggleBank(bank);
  }

  async onEnableNotifications(): Promise<void> {
    await this.financeBridge.openNotificationSettings();
  }

  async onRequestPostNotifications(): Promise<void> {
    await this.financeBridge.requestPostNotificationsPermission();
  }

  openCompleteModal(ev: PendingNotificationEvent): void {
    this.completingEvent.set(ev);
    this.completeAmount = ev.detectedAmountMinor ? String(ev.detectedAmountMinor / 100) : '';
    this.completeDirection = ev.detectedDirection ?? '';
    this.completeAccountId = ev.suggestedAccountId ?? '';
    this.completeCategoryId = ev.suggestedCategoryId ?? '';
    this.completeError.set(null);
  }

  async submitCompleteEvent(): Promise<void> {
    const ev = this.completingEvent();
    if (!ev) return;
    try {
      this.completeError.set(null);
      const amountMinor = ev.missingFields.includes('AMOUNT')
        ? parseCopToMinor(this.completeAmount, false)
        : undefined;
      if (ev.missingFields.includes('AMOUNT') && (!amountMinor || amountMinor <= 0)) {
        throw new Error('Ingresa un valor válido mayor a cero');
      }
      if (ev.missingFields.includes('DIRECTION') && !this.completeDirection) {
        throw new Error('Selecciona si fue ingreso o gasto');
      }
      if (ev.missingFields.includes('ACCOUNT') && !this.completeAccountId) {
        throw new Error('Selecciona una cuenta');
      }
      await this.financeBridge.resolvePendingNotificationEvent({
        id: ev.id,
        amountMinor,
        direction: this.completeDirection || undefined,
        accountId: this.completeAccountId || undefined,
        categoryId: this.completeCategoryId || undefined,
      });
      this.completingEvent.set(null);
      await this.refreshAll();
    } catch (err) {
      this.completeError.set(err instanceof Error ? err.message : 'Error registrando movimiento');
    }
  }

  async onDismissEvent(ev: PendingNotificationEvent): Promise<void> {
    await this.financeBridge.dismissPendingNotificationEvent(ev.id);
    await this.refreshAll();
  }

  reasonLabel(reason: string): string {
    switch (reason) {
      case 'MISSING_AMOUNT':
        return 'Falta monto';
      case 'UNVALIDATED_FORMAT':
        return 'Formato pendiente de validación';
      case 'UNMATCHED_FORMAT':
        return 'Formato desconocido';
      case 'ACCOUNT_NOT_MAPPED':
        return 'Cuenta por asignar';
      case 'MULTIPLE_ACCOUNTS':
        return 'Múltiples cuentas posibles';
      case 'INVALID_AMOUNT':
        return 'Monto ambiguo';
      case 'POSSIBLE_DUPLICATE':
        return 'Posible duplicado';
      case 'PENDING_REVIEW':
        return 'Pendiente de revisión';
      default:
        return reason;
    }
  }

  bankInitials(code: BankIntegrationStatus['code']): string {
    switch (code) {
      case 'NEQUI':
        return 'N';
      case 'NU':
        return 'nu';
      case 'CAJA_SOCIAL':
        return 'BCS';
    }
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
    this.tryAutoOpenRequestedEvent();
  }

  private tryAutoOpenRequestedEvent(): void {
    if (!this.requestedEventId) return;
    const match = this.pendingEvents().find((e) => e.id === this.requestedEventId);
    if (match) {
      this.requestedEventId = null;
      this.openCompleteModal(match);
    }
  }
}
