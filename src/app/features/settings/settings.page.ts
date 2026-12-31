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
  carOutline,
  cashOutline,
  checkmarkDoneOutline,
  closeOutline,
  cloudUploadOutline,
  createOutline,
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
  trashOutline,
  trendingUpOutline,
  walletOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import {
  AppSecuritySettings,
  Category,
  ClassificationRule,
  RuleMatchType,
} from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { ThemeService } from '../../core/services/theme.service';
import { EmptyStateComponent } from '../../shared/components/empty-state.component';
import {
  SheetPickerModalComponent,
  SheetPickerOption,
} from '../../shared/components/sheet-picker-modal.component';
import { formatBogotaDateTime, priorityLabel } from '../../shared/utils/format.utils';

@Component({
  selector: 'app-settings',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterLink,
    EmptyStateComponent,
    SheetPickerModalComponent,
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
    IonSelect,
    IonSelectOption,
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
        @if (securitySettings()?.backupReminderDue) {
          <div class="backup-reminder-banner" data-testid="backup-reminder-banner">
            <ion-icon name="shield-checkmark-outline"></ion-icon>
            <span>
              @if (!securitySettings()?.lastBackupAtUtcMillis) {
                Aún no has creado un respaldo cifrado <code>.pfbackup</code>.
              } @else if (securitySettings()?.schemaUpgradedSinceBackup) {
                La base de datos se actualizó (v{{ securitySettings()?.currentSchemaVersion }}). Crea un nuevo respaldo.
              } @else {
                Han pasado {{ securitySettings()?.daysSinceBackup }} días desde tu último respaldo.
              }
            </span>
          </div>
        }
        <div class="grouped-card">
          <ion-list lines="full">
            <ion-item>
              <div class="tool-icon indigo" slot="start">
                <ion-icon name="shield-checkmark-outline"></ion-icon>
              </div>
              <ion-label>
                <h2>Bloqueo biométrico / PIN</h2>
                <p>
                  Protege la interfaz sin pausar la captura en segundo plano
                </p>
              </ion-label>
              <ion-toggle
                slot="end"
                [checked]="securitySettings()?.appLockEnabled ?? false"
                (ionChange)="onToggleAppLock($event.detail.checked)"
                data-testid="app-lock-toggle"
              ></ion-toggle>
            </ion-item>
            @if (securitySettings()?.appLockEnabled) {
              <ion-item>
                <ion-select
                  label="Tiempo de gracia"
                  labelPlacement="stacked"
                  okText="Aceptar"
                  cancelText="Cancelar"
                  [value]="securitySettings()?.graceSeconds ?? 60"
                  (ionChange)="onGraceSecondsChange($event.detail.value)"
                >
                  <ion-select-option [value]="0">Inmediato</ion-select-option>
                  <ion-select-option [value]="30">30 segundos</ion-select-option>
                  <ion-select-option [value]="60">60 segundos</ion-select-option>
                  <ion-select-option [value]="300">5 minutos</ion-select-option>
                </ion-select>
              </ion-item>
            }
            <ion-item button [detail]="true" (click)="openBackupModal()" data-testid="open-backup-btn">
              <div class="tool-icon teal" slot="start">
                <ion-icon name="shield-checkmark-outline"></ion-icon>
              </div>
              <ion-label>
                <h2>Respaldo cifrado</h2>
                <p>
                  @if (securitySettings()?.lastBackupAtUtcMillis; as ts) {
                    Último respaldo: {{ formatBogotaDateTime(ts) }}
                  } @else {
                    Exportar o restaurar tus datos con contraseña
                  }
                </p>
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

        <div class="section-header-row">
          <div class="section-label">Reglas de clasificación ({{ rules().length }})</div>
          <ion-button
            size="small"
            fill="outline"
            (click)="openCreateRule()"
            aria-label="Crear regla de clasificación"
            data-testid="add-rule-btn"
          >
            <ion-icon slot="start" name="add-outline"></ion-icon>
            Nueva regla
          </ion-button>
        </div>
        <div class="grouped-card">
          @if (rules().length === 0) {
            <app-empty-state
              icon="pricetag-outline"
              title="Sin reglas configuradas"
              description="Crea reglas para clasificar automáticamente tus movimientos por comercio o palabra clave."
              actionLabel="Crear regla"
              (actionClick)="openCreateRule()"
            ></app-empty-state>
          } @else {
            <ion-list lines="full">
              @for (rule of rules(); track rule.id) {
                <ion-item
                  button
                  [detail]="false"
                  [class.rule-disabled]="!rule.enabled"
                  (click)="openEditRule(rule)"
                >
                  <div
                    class="tool-icon"
                    [style.background]="categoryColor(rule.categoryId) + '20'"
                    [style.color]="categoryColor(rule.categoryId)"
                    slot="start"
                  >
                    <ion-icon [name]="categoryIcon(rule.categoryId)"></ion-icon>
                  </div>
                  <ion-label>
                    <h2 class="rule-title-row">
                      <span>{{ rule.pattern }}</span>
                      <span class="pill-badge" [class.primary]="rule.priority >= 95">
                        {{ priorityLabel(rule.priority) }}
                      </span>
                      @if (!rule.enabled) {
                        <span class="pill-badge">Inactiva</span>
                      }
                    </h2>
                    <p>
                      {{ matchTypeLabel(rule.matchType) }} «{{ rule.pattern }}» → {{ categoryName(rule.categoryId) }}
                    </p>
                  </ion-label>
                  <ion-toggle
                    slot="end"
                    [checked]="rule.enabled"
                    (click)="$event.stopPropagation()"
                    (ionChange)="onToggleRuleEnabled(rule, $event.detail.checked)"
                    [attr.aria-label]="'Activar o desactivar regla ' + rule.pattern"
                    [attr.data-testid]="'rule-toggle-' + rule.id"
                  ></ion-toggle>
                </ion-item>
              }
            </ion-list>
          }
        </div>
      </div>

      <!-- Classification Rule Create / Edit Modal -->
      <ion-modal [isOpen]="ruleModalOpen()" (didDismiss)="closeRuleModal()">
        <ng-template>
          <ion-header>
            <ion-toolbar>
              <ion-title>{{ editingRuleId() ? 'Editar regla' : 'Nueva regla' }}</ion-title>
              <ion-buttons slot="end">
                <ion-button fill="clear" (click)="closeRuleModal()" aria-label="Cerrar">
                  <ion-icon slot="icon-only" name="close-outline"></ion-icon>
                </ion-button>
              </ion-buttons>
            </ion-toolbar>
          </ion-header>
          <ion-content class="ion-padding">
            <div class="grouped-card">
              <ion-list lines="full">
                <ion-item>
                  <ion-input
                    label="Texto o patrón"
                    labelPlacement="stacked"
                    placeholder="Ej. Netflix, D1, Nómina"
                    [(ngModel)]="rulePattern"
                  ></ion-input>
                </ion-item>
                <ion-item>
                  <ion-select
                    label="Tipo de coincidencia"
                    labelPlacement="stacked"
                    okText="Aceptar"
                    cancelText="Cancelar"
                    [(ngModel)]="ruleMatchType"
                  >
                    <ion-select-option value="CONTAINS">Si contiene el texto</ion-select-option>
                    <ion-select-option value="EXACT">Si es exactamente igual</ion-select-option>
                    <ion-select-option value="REGEX">Expresión regular (avanzado)</ion-select-option>
                  </ion-select>
                </ion-item>
                <ion-item button [detail]="true" (click)="ruleCategoryPickerOpen.set(true)">
                  <div
                    class="tool-icon"
                    [style.background]="categoryColor(ruleCategoryId) + '20'"
                    [style.color]="categoryColor(ruleCategoryId)"
                    slot="start"
                  >
                    <ion-icon [name]="categoryIcon(ruleCategoryId)"></ion-icon>
                  </div>
                  <ion-label>
                    <p>Categoría asignada</p>
                    <h3>{{ categoryName(ruleCategoryId) }}</h3>
                  </ion-label>
                </ion-item>
                <ion-item>
                  <ion-select
                    label="Prioridad"
                    labelPlacement="stacked"
                    okText="Aceptar"
                    cancelText="Cancelar"
                    [(ngModel)]="rulePriority"
                  >
                    <ion-select-option [value]="100">Alta (100)</ion-select-option>
                    <ion-select-option [value]="85">Media (85)</ion-select-option>
                    <ion-select-option [value]="70">Baja (70)</ion-select-option>
                  </ion-select>
                </ion-item>
                @if (editingRuleId()) {
                  <ion-item>
                    <ion-label>Regla activa</ion-label>
                    <ion-toggle slot="end" [(ngModel)]="ruleEnabled"></ion-toggle>
                  </ion-item>
                }
              </ion-list>
            </div>

            @if (ruleError()) {
              <p class="backup-error">{{ ruleError() }}</p>
            }

            <ion-button
              expand="block"
              class="ion-margin-top"
              [disabled]="ruleBusy()"
              (click)="saveRule()"
              data-testid="save-rule-btn"
            >
              {{ ruleBusy() ? 'Guardando...' : 'Guardar regla' }}
            </ion-button>

            @if (editingRuleId()) {
              <ion-button
                expand="block"
                fill="outline"
                color="danger"
                class="ion-margin-top"
                [disabled]="ruleBusy()"
                (click)="confirmDeleteRule()"
                data-testid="delete-rule-btn"
              >
                <ion-icon slot="start" name="trash-outline"></ion-icon>
                Eliminar regla
              </ion-button>
            }
          </ion-content>
        </ng-template>
      </ion-modal>

      <app-sheet-picker-modal
        [isOpen]="ruleCategoryPickerOpen()"
        title="Seleccionar categoría"
        [options]="ruleCategoryOptions()"
        [selectedValue]="ruleCategoryId"
        (selected)="ruleCategoryId = $event"
        (dismissed)="ruleCategoryPickerOpen.set(false)"
      ></app-sheet-picker-modal>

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
      .section-header-row {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
        margin: 14px 4px 6px;
      }
      .section-header-row .section-label {
        margin: 0;
      }
      .rule-title-row {
        display: flex;
        align-items: center;
        gap: 6px;
        flex-wrap: wrap;
      }
      .rule-disabled {
        opacity: 0.6;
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
      .backup-reminder-banner {
        display: flex;
        align-items: center;
        gap: 8px;
        padding: 10px 12px;
        margin: 0 2px 8px;
        border-radius: 12px;
        background: rgba(245, 158, 11, 0.14);
        color: var(--ion-text-color);
        font-size: 12px;
        line-height: 1.35;
      }
      .backup-reminder-banner ion-icon {
        font-size: 18px;
        color: #d97706;
        flex-shrink: 0;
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
  readonly securitySettings = signal<AppSecuritySettings | null>(null);
  readonly formatBogotaDateTime = formatBogotaDateTime;
  readonly priorityLabel = priorityLabel;
  readonly backupModalOpen = signal<boolean>(false);
  readonly backupBusy = signal<boolean>(false);
  readonly backupError = signal<string | null>(null);

  readonly ruleModalOpen = signal<boolean>(false);
  readonly ruleCategoryPickerOpen = signal<boolean>(false);
  readonly editingRuleId = signal<string | null>(null);
  readonly ruleBusy = signal<boolean>(false);
  readonly ruleError = signal<string | null>(null);

  rulePattern = '';
  ruleMatchType: RuleMatchType = 'CONTAINS';
  ruleCategoryId = '';
  rulePriority = 95;
  ruleEnabled = true;

  backupMode: 'export' | 'restore' = 'export';
  backupPassphrase = '';
  backupConfirm = '';

  constructor() {
    addIcons({
      addOutline,
      createOutline,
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
      trashOutline,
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

  ruleCategoryOptions(): SheetPickerOption[] {
    return this.categories().map((c) => ({
      value: c.id,
      label: `${c.name} (${c.type === 'INCOME' ? 'Ingreso' : 'Gasto'})`,
      icon: c.icon,
      color: c.color,
    }));
  }

  openCreateRule(): void {
    this.editingRuleId.set(null);
    this.rulePattern = '';
    this.ruleMatchType = 'CONTAINS';
    this.ruleCategoryId = this.categories()[0]?.id ?? '';
    this.rulePriority = 100;
    this.ruleEnabled = true;
    this.ruleError.set(null);
    this.ruleModalOpen.set(true);
  }

  openEditRule(rule: ClassificationRule): void {
    this.editingRuleId.set(rule.id);
    this.rulePattern = rule.pattern;
    this.ruleMatchType = rule.matchType;
    this.ruleCategoryId = rule.categoryId;
    this.rulePriority = rule.priority >= 95 ? 100 : rule.priority >= 80 ? 85 : 70;
    this.ruleEnabled = rule.enabled;
    this.ruleError.set(null);
    this.ruleModalOpen.set(true);
  }

  closeRuleModal(): void {
    this.ruleCategoryPickerOpen.set(false);
    this.ruleError.set(null);
    this.ruleModalOpen.set(false);
  }

  async onToggleRuleEnabled(rule: ClassificationRule, checked: boolean): Promise<void> {
    if (checked === rule.enabled) return;
    try {
      await this.bridge.updateClassificationRule({ id: rule.id, enabled: checked });
      await this.loadData();
    } catch (err) {
      const toast = await this.toastCtrl.create({
        message: err instanceof Error ? err.message : 'No se pudo actualizar la regla',
        duration: 2600,
        color: 'danger',
      });
      await toast.present();
    }
  }

  async saveRule(): Promise<void> {
    if (this.ruleBusy()) return;
    const cleanPattern = this.rulePattern.trim();
    if (!cleanPattern) {
      this.ruleError.set('Ingresa un texto o patrón para la regla.');
      return;
    }
    if (!this.ruleCategoryId) {
      this.ruleError.set('Selecciona una categoría.');
      return;
    }
    try {
      this.ruleBusy.set(true);
      this.ruleError.set(null);
      const id = this.editingRuleId();
      if (id) {
        await this.bridge.updateClassificationRule({
          id,
          pattern: cleanPattern,
          matchType: this.ruleMatchType,
          categoryId: this.ruleCategoryId,
          priority: this.rulePriority,
          enabled: this.ruleEnabled,
        });
      } else {
        await this.bridge.createClassificationRule({
          pattern: cleanPattern,
          matchType: this.ruleMatchType,
          categoryId: this.ruleCategoryId,
          priority: this.rulePriority,
        });
      }
      this.closeRuleModal();
      await this.loadData();
      const toast = await this.toastCtrl.create({
        message: id ? 'Regla actualizada' : 'Regla creada',
        duration: 2400,
        color: 'success',
      });
      await toast.present();
    } catch (err) {
      this.ruleError.set(err instanceof Error ? err.message : 'Error guardando la regla');
    } finally {
      this.ruleBusy.set(false);
    }
  }

  async confirmDeleteRule(): Promise<void> {
    const id = this.editingRuleId();
    if (!id || this.ruleBusy()) return;
    const alert = await this.alertCtrl.create({
      header: 'Eliminar regla',
      message: `¿Deseas eliminar la regla «${this.rulePattern}»? Los movimientos ya clasificados no cambiarán.`,
      buttons: [
        { text: 'Cancelar', role: 'cancel' },
        {
          text: 'Eliminar',
          role: 'destructive',
          handler: () => {
            void this.performDeleteRule(id);
          },
        },
      ],
    });
    await alert.present();
  }

  private async performDeleteRule(id: string): Promise<void> {
    try {
      this.ruleBusy.set(true);
      this.ruleError.set(null);
      await this.bridge.deleteClassificationRule(id);
      this.closeRuleModal();
      await this.loadData();
      const toast = await this.toastCtrl.create({
        message: 'Regla eliminada',
        duration: 2400,
        color: 'success',
      });
      await toast.present();
    } catch (err) {
      this.ruleError.set(err instanceof Error ? err.message : 'No se pudo eliminar la regla');
    } finally {
      this.ruleBusy.set(false);
    }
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
      await this.loadData();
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

  async onToggleAppLock(enabled: boolean): Promise<void> {
    const grace = this.securitySettings()?.graceSeconds ?? 60;
    const updated = await this.bridge.setAppLockSettings({ enabled, graceSeconds: grace });
    this.securitySettings.set(updated);
  }

  async onGraceSecondsChange(value: number): Promise<void> {
    const enabled = this.securitySettings()?.appLockEnabled ?? true;
    const updated = await this.bridge.setAppLockSettings({ enabled, graceSeconds: Number(value) });
    this.securitySettings.set(updated);
  }

  private async loadData(): Promise<void> {
    const [rules, categories, pendingCount, sec] = await Promise.all([
      this.bridge.getClassificationRules(),
      this.bridge.getCategories(),
      this.bridge.getOpenPendingCount(),
      this.bridge.getAppSecuritySettings().catch(() => null),
    ]);
    this.rules.set(rules);
    this.categories.set(categories);
    this.openPendingCount.set(pendingCount);
    if (sec) {
      this.securitySettings.set(sec);
    }
  }
}
