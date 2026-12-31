import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  IonBackButton,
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
  batteryChargingOutline,
  bugOutline,
  checkmarkCircleOutline,
  chevronDownOutline,
  chevronUpOutline,
  copyOutline,
  lockClosedOutline,
  notificationsOutline,
  refreshOutline,
  trashOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import {
  Account,
  BankIntegrationStatus,
  CajaSocialSmsConfig,
  CaptureHealthStatus,
  GoogleWalletConfig,
  ObfuscatedNotificationSample,
  PendingNotificationEvent,
} from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { bankShortCode, formatBogotaDateTime } from '../../shared/utils/format.utils';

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
    IonToggle,
    IonButton,
    IonIcon,
    IonNote,
    IonText,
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

        <!-- Capture health & battery card -->
        <ion-card class="status-card" data-testid="capture-health-card">
          <ion-card-content>
            <div class="compact-status">
              <div class="status-left">
                <span
                  class="status-dot"
                  [class.ok]="captureHealth()?.status === 'OK'"
                  [class.warn]="captureHealth()?.status === 'WARNING' || captureHealth()?.status === 'STALE' || captureHealth()?.status === 'NO_EVENTS_YET'"
                ></span>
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
            </div>

            @if (captureHealth(); as health) {
              <div class="health-details">
                <div class="health-row">
                  <span>Última notificación recibida</span>
                  <strong class="tabular-nums" data-testid="last-notif-label">
                    {{ lastNotificationLabel(health) }}
                  </strong>
                </div>
                @if (health.status === 'STALE') {
                  <div class="stale-warning" data-testid="stale-capture-warning">
                    <ion-icon name="alert-circle-outline"></ion-icon>
                    <span>
                      Han pasado {{ health.daysSinceLastNotification }} días sin recibir notificaciones bancarias.
                      Revisa el acceso y el ahorro de batería.
                    </span>
                  </div>
                }
                <div class="battery-box" data-testid="battery-guide-box">
                  <div class="battery-head">
                    <ion-icon name="battery-charging-outline"></ion-icon>
                    <strong>
                      Batería ({{ health.batteryGuideTitle }}) ·
                      {{ health.ignoringBatteryOptimizations ? 'Sin restricciones' : 'Optimizada' }}
                    </strong>
                  </div>
                  @if (!health.ignoringBatteryOptimizations || isSimulated()) {
                    <p class="battery-steps">{{ health.batteryGuideSteps }}</p>
                  }
                  @if (!isSimulated()) {
                    <ion-button
                      size="small"
                      fill="outline"
                      (click)="onOpenBatterySettings()"
                      data-testid="battery-settings-btn"
                    >
                      Configurar batería
                    </ion-button>
                  }
                </div>
              </div>
            }
          </ion-card-content>
        </ion-card>

        <!-- Link to dedicated /pending inbox -->
        @if (openPendingCount() > 0) {
          <ion-card class="context-card" data-testid="pending-inbox-link-card">
            <ion-card-content class="context-row">
              <div class="context-text">
                <strong>{{ openPendingCount() }} pendiente(s) por revisar</strong>
                <p>Ábrelos en la bandeja dedicada para completarlos o confirmarlos.</p>
              </div>
              <ion-button
                size="small"
                color="warning"
                routerLink="/pending"
                [queryParams]="{ returnTo: '/onboarding' }"
                data-testid="open-pending-inbox-btn"
              >
                Abrir
              </ion-button>
            </ion-card-content>
          </ion-card>
        }

        @if (missingAccountsBanks().length > 0) {
          <ion-card class="context-card" data-testid="missing-accounts-card">
            <ion-card-content class="context-row">
              <div class="context-text">
                <strong>Faltan cuentas por crear</strong>
                <p>Crea al menos una cuenta para {{ missingAccountsLabel() }}.</p>
              </div>
              <ion-button size="small" fill="outline" routerLink="/tabs/accounts">
                Crear
              </ion-button>
            </ion-card-content>
          </ion-card>
        }

        <!-- Banks list with toggles -->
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

        <!-- Google Wallet optional credit-card purchase detection (disabled by default) -->
        <ion-card class="context-card" data-testid="google-wallet-card">
          <ion-card-content>
            <div class="status-row">
              <div>
                <strong>Google Wallet — Tarjetas de crédito (opcional)</strong>
                <p class="sms-hint">
                  Envía compras con tarjeta detectadas a <strong>Pendientes</strong> para confirmación
                  manual (preselecciona tu tarjeta automáticamente si solo tienes una tarjeta de crédito activa).
                </p>
                <p class="sms-hint">
                  Evita duplicados cuando la app de tu banco o un SMS notifica la misma compra en pocos minutos.
                </p>
                <div class="wallet-badges">
                  <span class="pill-badge warning">Pendiente de muestras reales</span>
                  <span class="wallet-pkg" data-testid="google-wallet-install-status">
                    @if (isSimulated()) {
                      Simulación web · {{ googleWalletConfig().packageName }}
                    } @else if (googleWalletConfig().installed) {
                      App instalada · {{ googleWalletConfig().packageName }}
                    } @else {
                      App no detectada · {{ googleWalletConfig().packageName }}
                    }
                  </span>
                </div>
                <p class="sms-hint" style="margin-top: 6px;">
                  Activa el <strong>Modo captura de muestras (local)</strong> abajo para verificar el formato
                  exacto de notificación en tu dispositivo.
                </p>
              </div>
              <ion-toggle
                [checked]="googleWalletConfig().enabled"
                [disabled]="savingGoogleWallet()"
                (ionChange)="onGoogleWalletToggle($event.detail.checked)"
                data-testid="google-wallet-toggle"
              ></ion-toggle>
            </div>
          </ion-card-content>
        </ion-card>

        <!-- Local obfuscated sample-capture mode -->
        <ion-card class="context-card" data-testid="sample-capture-card">
          <ion-card-content>
            <button type="button" class="diag-toggle" (click)="showSampleCapture.set(!showSampleCapture())">
              <span class="toggle-title">
                <ion-icon name="bug-outline"></ion-icon>
                Modo captura de muestras (local)
              </span>
              <ion-icon [name]="showSampleCapture() ? 'chevron-up-outline' : 'chevron-down-outline'"></ion-icon>
            </button>
            @if (showSampleCapture()) {
              <div class="sample-panel">
                <div class="status-row">
                  <p class="sms-hint">
                    Solo en memoria mientras está activo. Oculta nombres, montos, teléfonos y referencias;
                    nunca guarda ni envía datos ni captura códigos OTP.
                  </p>
                  <ion-toggle
                    [checked]="sampleCaptureEnabled()"
                    (ionChange)="onSampleCaptureToggle($event.detail.checked)"
                    data-testid="sample-capture-toggle"
                  ></ion-toggle>
                </div>

                @if (capturedSamples().length > 0) {
                  <div class="sample-actions">
                    <ion-button size="small" fill="outline" (click)="copySamples()">
                      <ion-icon slot="start" name="copy-outline"></ion-icon>
                      Copiar ({{ capturedSamples().length }})
                    </ion-button>
                    <ion-button size="small" fill="clear" color="medium" (click)="clearSamples()">
                      <ion-icon slot="start" name="trash-outline"></ion-icon>
                      Limpiar
                    </ion-button>
                  </div>
                  @for (s of capturedSamples(); track s.id) {
                    <div class="sample-item">
                      <strong>{{ s.bankHint || s.packageName }} · {{ s.sourceType }}</strong>
                      <div>Título: {{ s.titleTemplate || '—' }}</div>
                      <div>Texto: {{ s.textTemplate || '—' }}</div>
                      @if (s.textLinesTemplates.length > 0) {
                        <div>Líneas: {{ s.textLinesTemplates.join(' | ') }}</div>
                      }
                    </div>
                  }
                } @else {
                  <p class="sms-hint" style="margin-top: 8px;">
                    {{ sampleCaptureEnabled() ? 'Esperando una notificación bancaria...' : 'Activa el interruptor para capturar plantillas ofuscadas.' }}
                  </p>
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
      .health-details {
        margin-top: 12px;
        padding-top: 10px;
        border-top: 1px solid var(--app-border-subtle);
      }
      .health-row {
        display: flex;
        align-items: center;
        justify-content: space-between;
        font-size: 12px;
        gap: 8px;
        color: var(--app-text-secondary);
      }
      .health-row strong {
        color: var(--ion-text-color);
      }
      .stale-warning {
        display: flex;
        align-items: flex-start;
        gap: 6px;
        margin-top: 8px;
        padding: 8px 10px;
        border-radius: 10px;
        background: rgba(245, 158, 11, 0.14);
        color: var(--ion-text-color);
        font-size: 12px;
      }
      .battery-box {
        margin-top: 10px;
        padding: 10px 12px;
        border-radius: 12px;
        background: var(--app-surface-subtle);
      }
      .battery-head {
        display: flex;
        align-items: center;
        gap: 6px;
        font-size: 12px;
      }
      .battery-steps {
        margin: 6px 0 8px;
        font-size: 12px;
        color: var(--app-text-secondary);
        line-height: 1.4;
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
        line-height: 1.35;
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
      .toggle-title {
        display: flex;
        align-items: center;
        gap: 6px;
      }
      .sample-panel {
        margin-top: 10px;
      }
      .sample-actions {
        display: flex;
        align-items: center;
        gap: 8px;
        margin-top: 10px;
      }
      .sample-item {
        margin-top: 8px;
        padding: 8px 10px;
        border-radius: 10px;
        background: var(--app-surface-subtle);
        font-size: 12px;
        line-height: 1.4;
        word-break: break-word;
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
      .unsaved-hint {
        margin: 8px 4px 0;
        font-size: 12px;
        color: var(--app-warning);
      }
      .wallet-badges {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 6px;
        margin-top: 6px;
      }
      .wallet-pkg {
        font-size: 11px;
        font-weight: 500;
        color: var(--app-text-secondary);
        word-break: break-all;
      }
    `,
  ],
})
export class OnboardingPage implements OnInit, OnDestroy {
  private readonly financeBridge = inject(FinanceBridgeService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly navCtrl = inject(NavController);
  private readonly toastCtrl = inject(ToastController);

  private sub?: Subscription;
  private routeSub?: Subscription;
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
  readonly pendingEvents = signal<PendingNotificationEvent[]>([]);
  readonly openPendingCount = signal<number>(0);
  readonly captureHealth = signal<CaptureHealthStatus | null>(null);
  readonly savingSms = signal<boolean>(false);
  readonly savingGoogleWallet = signal<boolean>(false);
  readonly googleWalletConfig = signal<GoogleWalletConfig>({
    enabled: false,
    packageName: 'com.google.android.apps.walletnfcrel',
    installed: false,
    formatValidated: false,
  });
  readonly showDiagnostics = signal<boolean>(false);
  readonly showSampleCapture = signal<boolean>(false);
  readonly sampleCaptureEnabled = signal<boolean>(false);
  readonly capturedSamples = signal<ObfuscatedNotificationSample[]>([]);
  readonly smsAvailableApps = signal<CajaSocialSmsConfig['availableApps']>([]);

  smsEnabled = false;
  smsPackage = '';
  smsSendersInput = '';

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

  constructor() {
    addIcons({
      notificationsOutline,
      lockClosedOutline,
      alertCircleOutline,
      checkmarkCircleOutline,
      refreshOutline,
      chevronDownOutline,
      chevronUpOutline,
      batteryChargingOutline,
      bugOutline,
      copyOutline,
      trashOutline,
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
        void this.router.navigate(['/pending'], {
          queryParams: { pendingEventId: targetId, returnTo: this.returnTo() },
          replaceUrl: true,
        });
      }
    });
    await this.refreshContextData();
    await Promise.all([this.loadSmsConfig(), this.loadGoogleWalletConfig()]);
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

  onNavigateExit(): void {
    void this.navCtrl.navigateBack(this.returnTo());
  }

  pendingCountForBank(code: BankIntegrationStatus['code']): number {
    return this.pendingEvents().filter((e) => e.bankCode === code).length;
  }

  lastNotificationLabel(health: CaptureHealthStatus): string {
    if (!health.lastNotificationAtUtcMillis) return 'Aún sin eventos';
    return formatBogotaDateTime(health.lastNotificationAtUtcMillis);
  }

  async onRefreshStatus(): Promise<void> {
    await this.refreshAll();
  }

  async onOpenBatterySettings(): Promise<void> {
    await this.financeBridge.openBatteryOptimizationSettings();
  }

  async onCheckboxChange(bank: BankIntegrationStatus, checked: boolean): Promise<void> {
    if (checked === bank.enabled) return;
    await this.financeBridge.toggleBank(bank);
  }

  async onSampleCaptureToggle(checked: boolean): Promise<void> {
    const status = await this.financeBridge.setSampleCaptureEnabled(checked);
    this.sampleCaptureEnabled.set(status.enabled);
    this.capturedSamples.set(status.samples);
  }

  async clearSamples(): Promise<void> {
    await this.financeBridge.clearSampleCapture();
    this.capturedSamples.set([]);
  }

  async copySamples(): Promise<void> {
    const payload = JSON.stringify(
      this.capturedSamples().map((s) => ({
        packageName: s.packageName,
        sourceType: s.sourceType,
        bankHint: s.bankHint,
        titleTemplate: s.titleTemplate,
        textTemplate: s.textTemplate,
        subTextTemplate: s.subTextTemplate,
        textLinesTemplates: s.textLinesTemplates,
      })),
      null,
      2,
    );
    try {
      if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(payload);
      }
      const toast = await this.toastCtrl.create({
        message: 'Plantillas ofuscadas copiadas al portapapeles',
        duration: 2200,
        color: 'success',
      });
      await toast.present();
    } catch {
      const toast = await this.toastCtrl.create({
        message: 'No se pudo copiar automáticamente',
        duration: 2200,
        color: 'warning',
      });
      await toast.present();
    }
  }

  async onSmsToggle(checked: boolean): Promise<void> {
    this.smsEnabled = checked;
    if (!checked) {
      await this.saveSmsConfig();
    }
  }

  async onGoogleWalletToggle(checked: boolean): Promise<void> {
    if (this.savingGoogleWallet() || checked === this.googleWalletConfig().enabled) return;
    try {
      this.savingGoogleWallet.set(true);
      const saved = await this.financeBridge.setGoogleWalletConfig({ enabled: checked });
      this.googleWalletConfig.set(saved);
      const toast = await this.toastCtrl.create({
        message: saved.enabled
          ? 'Google Wallet activado (revisión asistida)'
          : 'Google Wallet desactivado',
        duration: 2200,
        color: 'success',
      });
      await toast.present();
    } catch (err) {
      const toast = await this.toastCtrl.create({
        message: err instanceof Error ? err.message : 'Error guardando configuración de Google Wallet',
        duration: 3000,
        color: 'danger',
      });
      await toast.present();
    } finally {
      this.savingGoogleWallet.set(false);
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

  private async loadGoogleWalletConfig(): Promise<void> {
    const cfg = await this.financeBridge.getGoogleWalletConfig();
    this.googleWalletConfig.set(cfg);
  }

  private async refreshAll(): Promise<void> {
    await this.financeBridge.refreshStatus();
    await this.refreshContextData();
  }

  private async refreshContextData(): Promise<void> {
    const [accounts, pendingEvents, openPendingCount, health, sampleStatus, walletCfg] = await Promise.all([
      this.financeBridge.getAccounts(false),
      this.financeBridge.getPendingNotificationEvents(),
      this.financeBridge.getOpenPendingCount(),
      this.financeBridge.getCaptureHealth(),
      this.financeBridge.getSampleCaptureStatus(),
      this.financeBridge.getGoogleWalletConfig(),
    ]);
    this.accounts.set(accounts);
    this.pendingEvents.set(pendingEvents);
    this.openPendingCount.set(openPendingCount);
    this.captureHealth.set(health);
    this.sampleCaptureEnabled.set(sampleStatus.enabled);
    this.capturedSamples.set(sampleStatus.samples);
    this.googleWalletConfig.set(walletCfg);
  }
}
