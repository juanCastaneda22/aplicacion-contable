import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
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
  IonSegment,
  IonSegmentButton,
  IonTitle,
  IonToggle,
  IonToolbar,
  ToastController,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import {
  bagHandleOutline,
  carOutline,
  cashOutline,
  checkmarkDoneOutline,
  closeOutline,
  cloudUploadOutline,
  ellipsisHorizontalCircleOutline,
  flashOutline,
  gameControllerOutline,
  giftOutline,
  homeOutline,
  medkitOutline,
  moonOutline,
  notificationsOutline,
  pawOutline,
  pricetagOutline,
  repeatOutline,
  restaurantOutline,
  schoolOutline,
  shieldCheckmarkOutline,
  storefrontOutline,
  swapHorizontalOutline,
  timeOutline,
  trendingUpOutline,
  walletOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import { Category, ClassificationRule } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { ThemeService } from '../../core/services/theme.service';
import { EmptyStateComponent } from '../../shared/components/empty-state.component';
import { formatBogotaDateTime, priorityLabel } from '../../shared/utils/format.utils';

@Component({
  selector: 'app-settings',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterLink,
    EmptyStateComponent,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonButtons,
    IonButton,
    IonContent,
    IonList,
    IonItem,
    IonIcon,
    IonLabel,
    IonBadge,
    IonToggle,
    IonModal,
    IonInput,
    IonSegment,
    IonSegmentButton,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-title>Más</ion-title>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <div class="page-wrap">
        <div class="section-label">Herramientas</div>
        <div class="grouped-card">
          <ion-list lines="full">
            <ion-item button [detail]="true" routerLink="/pending" [queryParams]="{ returnTo: '/tabs/settings' }">
              <div class="tool-icon warning" slot="start">
                <ion-icon name="time-outline"></ion-icon>
              </div>
              <ion-label>
                <h2>Bandeja de pendientes</h2>
                <p>Avisos bancarios y movimientos por confirmar</p>
              </ion-label>
              @if (openPendingCount() > 0) {
                <ion-badge color="warning" slot="end" class="tabular-nums" data-testid="settings-pending-badge">
                  {{ openPendingCount() }}
                </ion-badge>
              }
            </ion-item>
            <ion-item button [detail]="true" routerLink="/onboarding" [queryParams]="{ returnTo: '/tabs/settings' }">
              <div class="tool-icon primary" slot="start">
                <ion-icon name="notifications-outline"></ion-icon>
              </div>
              <ion-label>
                <h2>Bancos y notificaciones</h2>
                <p>Permisos, salud de captura, batería y muestras</p>
              </ion-label>
            </ion-item>
            <ion-item button [detail]="true" routerLink="/transfers" [queryParams]="{ returnTo: '/tabs/settings' }">
              <div class="tool-icon indigo" slot="start">
                <ion-icon name="swap-horizontal-outline"></ion-icon>
              </div>
              <ion-label>
                <h2>Transferencias propias</h2>
                <p>Confirmar transferencias y pagos de tarjetas</p>
              </ion-label>
            </ion-item>
            <ion-item button [detail]="true" routerLink="/imports" [queryParams]="{ returnTo: '/tabs/settings' }">
              <div class="tool-icon blue" slot="start">
                <ion-icon name="cloud-upload-outline"></ion-icon>
              </div>
              <ion-label>
                <h2>Importar extractos</h2>
                <p>CSV activo · PDF y XLSX próximamente</p>
              </ion-label>
            </ion-item>
            <ion-item button [detail]="true" routerLink="/reconciliation" [queryParams]="{ returnTo: '/tabs/settings' }">
              <div class="tool-icon green" slot="start">
                <ion-icon name="checkmark-done-outline"></ion-icon>
              </div>
              <ion-label>
                <h2>Conciliación bancaria</h2>
                <p>Comparar saldo registrado frente al real</p>
              </ion-label>
            </ion-item>
          </ion-list>
        </div>

        <div class="section-label">Seguridad y respaldo</div>
        <div class="grouped-card">
          <ion-list lines="none">
            <ion-item button [detail]="true" (click)="openBackupModal()" data-testid="open-backup-btn">
              <div class="tool-icon teal" slot="start">
                <ion-icon name="shield-checkmark-outline"></ion-icon>
              </div>
              <ion-label>
                <h2>Respaldo cifrado</h2>
                <p>Exportar o restaurar tus datos con contraseña</p>
              </ion-label>
            </ion-item>
          </ion-list>
        </div>

        <div class="section-label">Apariencia</div>
        <div class="grouped-card">
          <ion-list lines="none">
            <ion-item>
              <div class="tool-icon slate" slot="start">
                <ion-icon name="moon-outline"></ion-icon>
              </div>
              <ion-label>
                <h2>Modo oscuro</h2>
                <p>{{ theme.isDark() ? 'Activado' : 'Desactivado' }}</p>
              </ion-label>
              <ion-toggle
                slot="end"
                [checked]="theme.isDark()"
                (ionChange)="theme.setDark($event.detail.checked)"
                data-testid="dark-mode-toggle"
              ></ion-toggle>
            </ion-item>
          </ion-list>
        </div>

        <div class="section-label">Reglas de clasificación ({{ rules().length }})</div>
        <div class="grouped-card">
          @if (rules().length === 0) {
            <app-empty-state
              icon="pricetag-outline"
              title="Sin reglas configuradas"
              description="Al recategorizar un movimiento podrás guardar reglas automáticas aquí."
            ></app-empty-state>
          } @else {
            <ion-list lines="full">
              @for (rule of rules(); track rule.id) {
                <ion-item>
                  <div
                    class="tool-icon"
                    [style.background]="categoryColor(rule.categoryId) + '20'"
                    [style.color]="categoryColor(rule.categoryId)"
                    slot="start"
                  >
                    <ion-icon [name]="categoryIcon(rule.categoryId)"></ion-icon>
                  </div>
                  <ion-label>
                    <h2>{{ rule.pattern }}</h2>
                    <p>
                      {{ matchTypeLabel(rule.matchType) }} «{{ rule.pattern }}» → {{ categoryName(rule.categoryId) }}
                    </p>
                  </ion-label>
                  <span class="pill-badge" [class.primary]="rule.priority >= 95" slot="end">
                    {{ priorityLabel(rule.priority) }}
                  </span>
                </ion-item>
              }
            </ion-list>
          }
        </div>
      </div>

      <!-- Encrypted Backup & Restore Modal -->
      <ion-modal [isOpen]="backupModalOpen()" (didDismiss)="closeBackupModal()">
        <ng-template>
          <ion-header>
            <ion-toolbar>
              <ion-title>Respaldo cifrado</ion-title>
              <ion-buttons slot="end">
                <ion-button fill="clear" (click)="closeBackupModal()" aria-label="Cerrar">
                  <ion-icon slot="icon-only" name="close-outline"></ion-icon>
                </ion-button>
              </ion-buttons>
            </ion-toolbar>
          </ion-header>
          <ion-content class="ion-padding">
            <ion-segment [(ngModel)]="backupMode" (ionChange)="backupError.set(null)">
              <ion-segment-button value="export">
                <ion-label>Exportar</ion-label>
              </ion-segment-button>
              <ion-segment-button value="restore">
                <ion-label>Restaurar</ion-label>
              </ion-segment-button>
            </ion-segment>

            <p class="backup-note">
              @if (backupMode === 'export') {
                El archivo se cifra en tu dispositivo con AES-256-GCM y PBKDF2 antes de guardarse.
                Guarda bien esta contraseña: no podemos recuperarla.
              } @else {
                Selecciona un archivo <code>.pfbackup</code> cifrado. La restauración solo reemplaza
                los datos locales si la contraseña y la integridad del archivo son válidas.
              }
            </p>

            <div class="grouped-card">
              <ion-list lines="full">
                <ion-item>
                  <ion-input
                    label="Contraseña (mínimo 8 caracteres)"
                    labelPlacement="stacked"
                    type="password"
                    [(ngModel)]="backupPassphrase"
                    autocomplete="new-password"
                  ></ion-input>
                </ion-item>
                @if (backupMode === 'export') {
                  <ion-item>
                    <ion-input
                      label="Confirmar contraseña"
                      labelPlacement="stacked"
                      type="password"
                      [(ngModel)]="backupConfirm"
                      autocomplete="new-password"
                    ></ion-input>
                  </ion-item>
                }
              </ion-list>
            </div>

            @if (backupError()) {
              <p class="backup-error">{{ backupError() }}</p>
            }

            <ion-button
              expand="block"
              class="ion-margin-top"
              [color]="backupMode === 'restore' ? 'warning' : 'primary'"
              [disabled]="backupBusy()"
              (click)="backupMode === 'export' ? onExportBackup() : confirmRestoreBackup()"
              data-testid="backup-submit-btn"
            >
              {{ backupMode === 'export' ? 'Guardar respaldo cifrado' : 'Elegir archivo y restaurar' }}
            </ion-button>
          </ion-content>
        </ng-template>
      </ion-modal>
    </ion-content>
  `,
  styles: [
    `
      .page-wrap {
        max-width: 600px;
        margin: 0 auto;
        padding-bottom: 24px;
      }
      .section-label {
        font-size: 12px;
        font-weight: 700;
        color: var(--app-text-secondary);
        margin: 14px 4px 6px;
        text-transform: uppercase;
        letter-spacing: 0.03em;
      }
      .section-label:first-child {
        margin-top: 2px;
      }
      .tool-icon {
        width: 36px;
        height: 36px;
        border-radius: 10px;
        display: flex;
        align-items: center;
        justify-content: center;
        font-size: 18px;
        flex-shrink: 0;
      }
      .tool-icon.primary {
        background: var(--app-primary-soft);
        color: var(--ion-color-primary);
      }
      .tool-icon.indigo {
        background: rgba(99, 102, 241, 0.14);
        color: #6366f1;
      }
      .tool-icon.blue {
        background: rgba(37, 99, 235, 0.14);
        color: #2563eb;
      }
      .tool-icon.green {
        background: var(--app-income-soft);
        color: var(--app-income);
      }
      .tool-icon.slate {
        background: var(--app-surface-subtle);
        color: var(--ion-text-color);
      }
      .tool-icon.warning {
        background: rgba(245, 158, 11, 0.16);
        color: #d97706;
      }
      .tool-icon.teal {
        background: rgba(13, 148, 136, 0.16);
        color: #0d9488;
      }
      .backup-note {
        font-size: 13px;
        color: var(--app-text-secondary);
        margin: 14px 4px;
        line-height: 1.45;
      }
      .backup-error {
        font-size: 13px;
        color: var(--app-expense);
        margin: 10px 4px 0;
      }
    `,
  ],
})
export class SettingsPage implements OnInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private readonly alertCtrl = inject(AlertController);
  private readonly toastCtrl = inject(ToastController);
  readonly theme = inject(ThemeService);
  private sub?: Subscription;

  readonly rules = signal<ClassificationRule[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly openPendingCount = signal<number>(0);
  readonly priorityLabel = priorityLabel;
  readonly backupModalOpen = signal<boolean>(false);
  readonly backupBusy = signal<boolean>(false);
  readonly backupError = signal<string | null>(null);

  backupMode: 'export' | 'restore' = 'export';
  backupPassphrase = '';
  backupConfirm = '';

  constructor() {
    addIcons({
      timeOutline,
      notificationsOutline,
      swapHorizontalOutline,
      cloudUploadOutline,
      checkmarkDoneOutline,
      shieldCheckmarkOutline,
      closeOutline,
      moonOutline,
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
    await this.bridge.initialize();
    this.sub = this.bridge.transactionsChanged$.subscribe(() => void this.loadData());
    await this.loadData();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  matchTypeLabel(matchType: ClassificationRule['matchType']): string {
    switch (matchType) {
      case 'EXACT':
        return 'Si es igual a';
      case 'CONTAINS':
        return 'Si contiene';
      case 'REGEX':
        return 'Patrón';
    }
  }

  categoryName(categoryId: string): string {
    return this.categories().find((c) => c.id === categoryId)?.name ?? 'Sin categoría';
  }

  categoryIcon(categoryId: string): string {
    return this.categories().find((c) => c.id === categoryId)?.icon ?? 'pricetag-outline';
  }

  categoryColor(categoryId: string): string {
    return this.categories().find((c) => c.id === categoryId)?.color ?? '#9ca3af';
  }

  openBackupModal(): void {
    this.backupMode = 'export';
    this.backupPassphrase = '';
    this.backupConfirm = '';
    this.backupError.set(null);
    this.backupModalOpen.set(true);
  }

  closeBackupModal(): void {
    this.backupPassphrase = '';
    this.backupConfirm = '';
    this.backupError.set(null);
    this.backupModalOpen.set(false);
  }

  async onExportBackup(): Promise<void> {
    if (this.backupBusy()) return;
    if (this.backupPassphrase.length < 8) {
      this.backupError.set('La contraseña debe tener al menos 8 caracteres.');
      return;
    }
    if (this.backupPassphrase !== this.backupConfirm) {
      this.backupError.set('Las contraseñas no coinciden.');
      return;
    }
    const passphrase = this.backupPassphrase;
    try {
      this.backupBusy.set(true);
      this.backupError.set(null);
      const res = await this.bridge.exportEncryptedBackup(passphrase);
      if (res.cancelled) return;
      this.closeBackupModal();
      const toast = await this.toastCtrl.create({
        message: `Respaldo cifrado guardado${res.fileName ? ': ' + res.fileName : ''}`,
        duration: 3000,
        color: 'success',
      });
      await toast.present();
    } catch (err) {
      this.backupError.set(err instanceof Error ? err.message : 'Error al exportar respaldo');
    } finally {
      this.backupPassphrase = '';
      this.backupConfirm = '';
      this.backupBusy.set(false);
    }
  }

  async confirmRestoreBackup(): Promise<void> {
    if (this.backupBusy()) return;
    if (!this.backupPassphrase) {
      this.backupError.set('Ingresa la contraseña del respaldo.');
      return;
    }
    const alert = await this.alertCtrl.create({
      header: 'Restaurar respaldo',
      message:
        'Si el archivo y la contraseña son válidos, tus datos locales actuales serán reemplazados por los del respaldo.',
      buttons: [
        { text: 'Cancelar', role: 'cancel' },
        {
          text: 'Continuar',
          role: 'destructive',
          handler: () => {
            void this.runRestoreBackup();
          },
        },
      ],
    });
    await alert.present();
  }

  private async runRestoreBackup(): Promise<void> {
    const passphrase = this.backupPassphrase;
    try {
      this.backupBusy.set(true);
      this.backupError.set(null);
      const res = await this.bridge.importEncryptedBackup(passphrase);
      if (res.cancelled) return;
      this.closeBackupModal();
      await this.loadData();
      const dateText = res.exportedAtUtcMillis
        ? ` (${formatBogotaDateTime(res.exportedAtUtcMillis)})`
        : '';
      const toast = await this.toastCtrl.create({
        message: `Respaldo restaurado${dateText}: ${res.transactionsRestored ?? 0} movimientos y ${res.accountsRestored ?? 0} cuentas`,
        duration: 3500,
        color: 'success',
      });
      await toast.present();
    } catch (err) {
      this.backupError.set(err instanceof Error ? err.message : 'Error al restaurar respaldo');
    } finally {
      this.backupPassphrase = '';
      this.backupBusy.set(false);
    }
  }

  private async loadData(): Promise<void> {
    const [rules, categories, pendingCount] = await Promise.all([
      this.bridge.getClassificationRules(),
      this.bridge.getCategories(),
      this.bridge.getOpenPendingCount(),
    ]);
    this.rules.set(rules);
    this.categories.set(categories);
    this.openPendingCount.set(pendingCount);
  }
}
