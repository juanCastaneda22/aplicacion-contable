import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  IonBadge,
  IonButton,
  IonCard,
  IonCardContent,
  IonCheckbox,
  IonContent,
  IonHeader,
  IonIcon,
  IonItem,
  IonLabel,
  IonList,
  IonNote,
  IonText,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import { alertCircleOutline, checkmarkCircleOutline, lockClosedOutline, notificationsOutline } from 'ionicons/icons';
import { BankIntegrationStatus } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';

@Component({
  selector: 'app-onboarding',
  standalone: true,
  imports: [
    CommonModule,
    RouterLink,
    IonHeader,
    IonToolbar,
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
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-title>Configuración inicial</ion-title>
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
          <ion-card-content class="status-row">
            <span>Estado del servicio</span>
            <ion-badge [color]="statusBadgeColor()">
              {{ statusBadgeLabel() }}
            </ion-badge>
          </ion-card-content>
        </ion-card>

        <ion-list lines="full" class="bank-list">
          @for (bank of banks(); track bank.code) {
            <ion-item button (click)="onToggleBank(bank)" [detail]="false">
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
                </p>
                @if (!bank.packageVerified) {
                  <ion-note color="warning">Pendiente de validación de formato</ion-note>
                }
              </ion-label>
              <ion-checkbox
                slot="end"
                [checked]="bank.enabled"
                (click)="$event.stopPropagation()"
                (ionChange)="onToggleBank(bank)"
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
          routerLink="/dashboard"
          data-testid="manual-mode-btn"
        >
          Continuar en modo manual
        </ion-button>
      </div>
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

      .status-card {
        margin: 12px 0;
      }

      .status-row {
        display: flex;
        align-items: center;
        justify-content: space-between;
        font-weight: 600;
      }

      .bank-list {
        border-radius: 12px;
        overflow: hidden;
        margin-bottom: 16px;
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
    `,
  ],
})
export class OnboardingPage implements OnInit, OnDestroy {
  private readonly financeBridge = inject(FinanceBridgeService);
  private readonly visibilityHandler = () => {
    if (typeof document !== 'undefined' && document.visibilityState === 'visible') {
      void this.financeBridge.refreshStatus();
    }
  };

  readonly banks = computed(() => this.financeBridge.integrationStatus().banks);
  readonly accessStatus = this.financeBridge.accessStatus;
  readonly permissionWarning = this.financeBridge.permissionWarning;

  readonly statusBadgeColor = computed(() => {
    const status = this.accessStatus();
    if (status.granted && status.connected) return 'success';
    if (status.granted) return 'warning';
    return 'medium';
  });

  readonly statusBadgeLabel = computed(() => {
    const status = this.accessStatus();
    if (status.granted && status.connected) return 'Conectado';
    if (status.granted) return 'Permiso concedido · Reconectando';
    return 'Sin permiso';
  });

  constructor() {
    addIcons({
      notificationsOutline,
      lockClosedOutline,
      alertCircleOutline,
      checkmarkCircleOutline,
    });
  }

  async ngOnInit(): Promise<void> {
    await this.financeBridge.initialize();
    if (typeof document !== 'undefined') {
      document.addEventListener('visibilitychange', this.visibilityHandler);
    }
  }

  ngOnDestroy(): void {
    if (typeof document !== 'undefined') {
      document.removeEventListener('visibilitychange', this.visibilityHandler);
    }
  }

  async onToggleBank(bank: BankIntegrationStatus): Promise<void> {
    await this.financeBridge.toggleBank(bank);
  }

  async onEnableNotifications(): Promise<void> {
    await this.financeBridge.openNotificationSettings();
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
}
