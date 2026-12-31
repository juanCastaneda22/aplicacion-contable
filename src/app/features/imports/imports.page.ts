import { CommonModule } from '@angular/common';
import { Component, ElementRef, OnDestroy, OnInit, ViewChild, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import {
  IonAccordion,
  IonAccordionGroup,
  IonBackButton,
  IonButton,
  IonButtons,
  IonCard,
  IonCardContent,
  IonCardHeader,
  IonCardTitle,
  IonContent,
  IonHeader,
  IonIcon,
  IonItem,
  IonLabel,
  IonList,
  IonNote,
  IonSpinner,
  IonTitle,
  IonToolbar,
  NavController,
  ToastController,
} from '@ionic/angular/standalone';
import { Subscription } from 'rxjs';
import { addIcons } from 'ionicons';
import {
  closeCircleOutline,
  cloudUploadOutline,
  documentTextOutline,
} from 'ionicons/icons';
import {
  Account,
  ImportHistoryRecord,
  StatementFormat,
  StatementImportPreview,
} from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { EmptyStateComponent } from '../../shared/components/empty-state.component';
import {
  SheetPickerModalComponent,
  SheetPickerOption,
} from '../../shared/components/sheet-picker-modal.component';
import {
  bankShortCode,
  formatAccountLabel,
  formatBogotaDateTime,
  formatCopMinor,
} from '../../shared/utils/format.utils';

@Component({
  selector: 'app-imports',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    EmptyStateComponent,
    SheetPickerModalComponent,
    IonHeader,
    IonToolbar,
    IonButtons,
    IonBackButton,
    IonTitle,
    IonContent,
    IonCard,
    IonCardHeader,
    IonCardTitle,
    IonCardContent,
    IonAccordionGroup,
    IonAccordion,
    IonList,
    IonItem,
    IonLabel,
    IonButton,
    IonIcon,
    IonNote,
    IonSpinner,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-buttons slot="start">
          <ion-back-button [defaultHref]="returnTo()"></ion-back-button>
        </ion-buttons>
        <ion-title>Importar extractos</ion-title>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <div class="page-wrap">
        <div class="grouped-card">
          <ion-list lines="full">
            <ion-item button [detail]="true" (click)="accountPickerOpen.set(true)">
              <ion-label>
                <p>Cuenta</p>
                <h3>{{ selectedAccountLabel() }}</h3>
              </ion-label>
            </ion-item>
            <ion-item button [detail]="true" (click)="formatPickerOpen.set(true)">
              <ion-label>
                <p>Formato</p>
                <h3>{{ selectedFormatLabel() }}</h3>
              </ion-label>
            </ion-item>
          </ion-list>
        </div>

        <ion-accordion-group class="csv-accordion">
          <ion-accordion value="csv-format">
            <ion-item slot="header">
              <ion-label>Ver formato de columnas CSV</ion-label>
            </ion-item>
            <div class="ion-padding code-wrap" slot="content">
              <code>date,description,amount,direction,type,reference</code>
            </div>
          </ion-accordion>
        </ion-accordion-group>

        <!-- Custom dropzone replacing native file input -->
        <input
          #fileInput
          type="file"
          hidden
          accept=".csv,.pdf,.xlsx"
          (change)="onFileSelected($event)"
        />
        @if (!fileName) {
          <button type="button" class="dropzone" (click)="fileInput.click()">
            <ion-icon name="cloud-upload-outline"></ion-icon>
            <strong>Toca para seleccionar archivo</strong>
            <span>CSV, PDF o XLSX</span>
          </button>
        } @else {
          <div class="selected-file-card">
            <ion-icon name="document-text-outline" class="file-icon"></ion-icon>
            <div class="file-meta">
              <strong>{{ fileName }}</strong>
              <span class="tabular-nums">{{ formatFileSize(fileSizeBytes) }}</span>
            </div>
            <ion-button fill="clear" color="medium" (click)="clearFile()" aria-label="Quitar archivo">
              <ion-icon slot="icon-only" name="close-circle-outline"></ion-icon>
            </ion-button>
          </div>
        }

        @if (statusMessage()) {
          <p class="status-msg" [class.error]="isErrorMessage()">{{ statusMessage() }}</p>
        }

        <ion-button
          expand="block"
          class="ion-margin-top"
          [disabled]="saving() || readingFile() || !selectedAccountId || !contentBase64"
          (click)="runPreview()"
        >
          @if (readingFile()) {
            <ion-spinner name="crescent" class="btn-spinner"></ion-spinner>
            Leyendo archivo...
          } @else if (saving() && !preview()) {
            <ion-spinner name="crescent" class="btn-spinner"></ion-spinner>
            Analizando...
          } @else {
            Analizar archivo
          }
        </ion-button>

        @if (preview(); as p) {
          <ion-card [color]="!p.supported || p.alreadyImported ? 'warning' : undefined" class="ion-margin-top">
            <ion-card-header>
              <ion-card-title>Vista previa: {{ p.fileName }}</ion-card-title>
            </ion-card-header>
            <ion-card-content>
              @if (p.errorMessage) {
                <p>{{ p.errorMessage }}</p>
              } @else {
                <p class="tabular-nums">Encontrados: <strong>{{ p.totalFound }}</strong></p>
                <p class="tabular-nums">
                  Nuevos: <strong>{{ p.newCount }}</strong> ·
                  Duplicados: <strong>{{ p.duplicateCount }}</strong> ·
                  Pendientes: <strong>{{ p.pendingCount }}</strong>
                </p>
                <p class="tabular-nums">Ingresos nuevos: <strong>{{ formatCopMinor(p.newIncomeMinor) }}</strong></p>
                <p class="tabular-nums">Gastos nuevos: <strong>{{ formatCopMinor(p.newExpenseMinor) }}</strong></p>
                <ion-button
                  expand="block"
                  color="primary"
                  class="ion-margin-top"
                  [disabled]="saving() || !p.supported || p.alreadyImported"
                  (click)="confirmImport()"
                >
                  @if (saving()) {
                    <ion-spinner name="crescent" class="btn-spinner"></ion-spinner>
                    Importando...
                  } @else {
                    Confirmar importación
                  }
                </ion-button>
              }
            </ion-card-content>
          </ion-card>
        }

        <div class="section-label">Historial de importaciones</div>
        <div class="grouped-card">
          @if (history().length === 0) {
            <app-empty-state
              icon="document-text-outline"
              title="Sin importaciones aún"
              description="Los extractos que importes aparecerán registrados aquí."
            ></app-empty-state>
          } @else {
            <ion-list lines="full">
              @for (item of history(); track item.id) {
                <ion-item>
                  <ion-label>
                    <h3>{{ item.fileName }}</h3>
                    <p class="tabular-nums">{{ item.fileFormat }} · {{ item.importedCount }} movimientos</p>
                    <ion-note>{{ formatBogotaDateTime(item.createdAt) }}</ion-note>
                  </ion-label>
                  <span class="pill-badge income" slot="end">Completada</span>
                </ion-item>
              }
            </ion-list>
          }
        </div>
      </div>

      <app-sheet-picker-modal
        [isOpen]="accountPickerOpen()"
        title="Seleccionar cuenta"
        [options]="accountOptions()"
        [selectedValue]="selectedAccountId"
        (selected)="onAccountPicked($event)"
        (dismissed)="accountPickerOpen.set(false)"
      ></app-sheet-picker-modal>

      <app-sheet-picker-modal
        [isOpen]="formatPickerOpen()"
        title="Seleccionar formato"
        [options]="formatOptions"
        [selectedValue]="selectedFormat"
        (selected)="onFormatPicked($event)"
        (dismissed)="formatPickerOpen.set(false)"
      ></app-sheet-picker-modal>
    </ion-content>
  `,
  styles: [
    `
      .page-wrap {
        max-width: 600px;
        margin: 0 auto;
        padding-bottom: 24px;
      }
      .csv-accordion {
        margin-bottom: 12px;
        border-radius: 14px;
        overflow: hidden;
        border: 1px solid var(--app-border-subtle);
      }
      .code-wrap {
        background: var(--app-surface-subtle);
        overflow-x: auto;
      }
      .code-wrap code {
        font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
        font-size: 12px;
        white-space: nowrap;
      }
      .dropzone {
        width: 100%;
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: 6px;
        padding: 28px 16px;
        border: 1.5px dashed var(--app-border-subtle);
        border-radius: 16px;
        background: var(--app-surface);
        color: var(--ion-text-color);
        cursor: pointer;
      }
      .dropzone ion-icon {
        font-size: 32px;
        color: var(--ion-color-primary);
      }
      .dropzone span {
        font-size: 12px;
        color: var(--app-text-secondary);
      }
      .selected-file-card {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 12px 14px;
        border-radius: 16px;
        background: var(--app-surface);
        border: 1px solid var(--app-border-subtle);
      }
      .file-icon {
        font-size: 26px;
        color: var(--ion-color-primary);
      }
      .file-meta {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
      }
      .file-meta strong {
        font-size: 14px;
        overflow-wrap: anywhere;
      }
      .file-meta span {
        font-size: 12px;
        color: var(--app-text-secondary);
      }
      .status-msg {
        margin-top: 10px;
        font-size: 13px;
        color: var(--ion-color-primary);
      }
      .status-msg.error {
        color: var(--app-expense);
      }
      .btn-spinner {
        width: 18px;
        height: 18px;
        margin-right: 8px;
      }
      .section-label {
        font-size: 12px;
        font-weight: 700;
        color: var(--app-text-secondary);
        margin: 20px 4px 6px;
        text-transform: uppercase;
        letter-spacing: 0.03em;
      }
    `,
  ],
})
export class ImportsPage implements OnInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private readonly route = inject(ActivatedRoute);
  private readonly navCtrl = inject(NavController);
  private readonly toastCtrl = inject(ToastController);
  private sub?: Subscription;
  private routeSub?: Subscription;
  @ViewChild('fileInput') fileInput?: ElementRef<HTMLInputElement>;

  readonly returnTo = signal<string>('/tabs/settings');
  readonly accounts = signal<Account[]>([]);
  readonly history = signal<ImportHistoryRecord[]>([]);
  readonly preview = signal<StatementImportPreview | null>(null);
  readonly statusMessage = signal<string | null>(null);
  readonly isErrorMessage = signal<boolean>(false);
  readonly readingFile = signal<boolean>(false);
  readonly saving = signal(false);
  private static readonly MAX_IMPORT_FILE_BYTES = 5 * 1024 * 1024; // 5 MB safety limit
  readonly accountPickerOpen = signal(false);
  readonly formatPickerOpen = signal(false);

  selectedAccountId = '';
  selectedFormat: StatementFormat = 'CSV';
  fileName = '';
  fileSizeBytes = 0;
  contentBase64 = '';

  readonly formatOptions: SheetPickerOption[] = [
    { value: 'CSV', label: 'CSV (activo)', subtitle: 'Plantilla estándar de columnas' },
    { value: 'PDF_NEQUI', label: 'PDF Nequi', subtitle: 'Próximamente', disabled: true },
    { value: 'PDF_NU', label: 'PDF Nu', subtitle: 'Próximamente', disabled: true },
    { value: 'PDF_CAJA_SOCIAL', label: 'PDF Banco Caja Social', subtitle: 'Próximamente', disabled: true },
    { value: 'XLSX', label: 'Excel XLSX', subtitle: 'Próximamente', disabled: true },
  ];

  readonly accountOptions = computed<SheetPickerOption[]>(() =>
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

  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDateTime = formatBogotaDateTime;

  constructor() {
    addIcons({ cloudUploadOutline, documentTextOutline, closeCircleOutline });
  }

  async ngOnInit(): Promise<void> {
    await this.bridge.initialize();
    this.routeSub = this.route.queryParamMap.subscribe((params) => {
      const rawReturnTo = params.get('returnTo');
      if (rawReturnTo && rawReturnTo.startsWith('/') && !rawReturnTo.startsWith('//')) {
        this.returnTo.set(rawReturnTo);
      }
    });
    this.sub = this.bridge.transactionsChanged$.subscribe(() => void this.refreshData());
    await this.refreshData();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
    this.routeSub?.unsubscribe();
  }

  private async refreshData(): Promise<void> {
    const [accounts, history] = await Promise.all([
      this.bridge.getAccounts(false),
      this.bridge.getImportHistory(),
    ]);
    this.accounts.set(accounts);
    if (!this.selectedAccountId && accounts.length === 1) {
      this.selectedAccountId = accounts[0].id;
    } else if (this.selectedAccountId && !accounts.some((a) => a.id === this.selectedAccountId)) {
      this.selectedAccountId = accounts.length === 1 ? accounts[0].id : '';
    }
    this.history.set(history);
  }

  selectedAccountLabel(): string {
    const acc = this.accounts().find((a) => a.id === this.selectedAccountId);
    return acc ? formatAccountLabel(acc.name, acc.bankCode) : 'Seleccionar cuenta';
  }

  selectedFormatLabel(): string {
    return this.formatOptions.find((f) => f.value === this.selectedFormat)?.label ?? this.selectedFormat;
  }

  onAccountPicked(id: string): void {
    this.selectedAccountId = id;
    this.invalidatePreview();
  }

  onFormatPicked(format: string): void {
    this.selectedFormat = format as StatementFormat;
    this.invalidatePreview();
  }

  invalidatePreview(): void {
    this.preview.set(null);
    this.statusMessage.set(null);
    this.isErrorMessage.set(false);
  }

  clearFile(): void {
    this.fileName = '';
    this.fileSizeBytes = 0;
    this.contentBase64 = '';
    if (this.fileInput?.nativeElement) {
      this.fileInput.nativeElement.value = '';
    }
    this.invalidatePreview();
  }

  formatFileSize(bytes: number): string {
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  }

  async onFileSelected(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;
    if (file.size > ImportsPage.MAX_IMPORT_FILE_BYTES) {
      this.clearFile();
      this.isErrorMessage.set(true);
      this.statusMessage.set('El archivo supera el tamaño máximo permitido de 5 MB.');
      return;
    }
    this.readingFile.set(true);
    try {
      this.fileName = file.name;
      this.fileSizeBytes = file.size;
      const buffer = await file.arrayBuffer();
      const bytes = new Uint8Array(buffer);
      const chunkSize = 0x8000;
      const chunks: string[] = [];
      for (let i = 0; i < bytes.length; i += chunkSize) {
        const sub = bytes.subarray(i, i + chunkSize);
        chunks.push(String.fromCharCode(...sub));
      }
      this.contentBase64 = btoa(chunks.join(''));
      this.preview.set(null);
      this.isErrorMessage.set(false);
      this.statusMessage.set(null);
    } catch {
      this.clearFile();
      this.isErrorMessage.set(true);
      this.statusMessage.set('No se pudo leer el archivo seleccionado.');
    } finally {
      this.readingFile.set(false);
    }
  }

  async runPreview(): Promise<void> {
    if (this.saving() || this.readingFile()) return;
    try {
      this.saving.set(true);
      this.isErrorMessage.set(false);
      this.statusMessage.set(null);
      const result = await this.bridge.previewStatementImport({
        accountId: this.selectedAccountId,
        fileName: this.fileName,
        format: this.selectedFormat,
        contentBase64: this.contentBase64,
      });
      this.preview.set(result);
    } catch (err) {
      this.preview.set(null);
      this.isErrorMessage.set(true);
      this.statusMessage.set(err instanceof Error ? err.message : 'Error analizando el archivo');
    } finally {
      this.saving.set(false);
    }
  }

  async confirmImport(): Promise<void> {
    if (this.saving()) return;
    try {
      this.saving.set(true);
      const record = await this.bridge.confirmStatementImport({
        accountId: this.selectedAccountId,
        fileName: this.fileName,
        format: this.selectedFormat,
        contentBase64: this.contentBase64,
      });
      this.clearFile();
      this.isErrorMessage.set(false);
      this.statusMessage.set(`Importación completada: ${record.importedCount} movimientos.`);
      this.history.set(await this.bridge.getImportHistory());
      const toast = await this.toastCtrl.create({
        message: `Importación completada: ${record.importedCount} movimientos.`,
        duration: 3500,
        color: 'success',
        buttons: [
          {
            text: 'Ver movimientos',
            handler: () => {
              void this.navCtrl.navigateRoot('/tabs/transactions');
            },
          },
        ],
      });
      await toast.present();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Error confirmando la importación';
      this.isErrorMessage.set(true);
      this.statusMessage.set(msg);
      const toast = await this.toastCtrl.create({ message: msg, duration: 3000, color: 'danger' });
      await toast.present();
    } finally {
      this.saving.set(false);
    }
  }
}
