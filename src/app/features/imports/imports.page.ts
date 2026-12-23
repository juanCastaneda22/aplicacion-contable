import { CommonModule } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  IonBackButton,
  IonBadge,
  IonButton,
  IonButtons,
  IonCard,
  IonCardContent,
  IonCardHeader,
  IonCardTitle,
  IonContent,
  IonHeader,
  IonItem,
  IonLabel,
  IonList,
  IonNote,
  IonSelect,
  IonSelectOption,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import {
  Account,
  ImportHistoryRecord,
  StatementFormat,
  StatementImportPreview,
} from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { bankLabel, formatBogotaDateTime, formatCopMinor } from '../../shared/utils/format.utils';

@Component({
  selector: 'app-imports',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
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
    IonList,
    IonItem,
    IonLabel,
    IonSelect,
    IonSelectOption,
    IonButton,
    IonBadge,
    IonNote,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-buttons slot="start">
          <ion-back-button defaultHref="/tabs/settings"></ion-back-button>
        </ion-buttons>
        <ion-title>Importar extractos</ion-title>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <ion-card>
        <ion-card-header>
          <ion-card-title>Nueva importación</ion-card-title>
        </ion-card-header>
        <ion-card-content>
          <ion-item>
            <ion-select label="Cuenta" labelPlacement="stacked" [(ngModel)]="selectedAccountId">
              @for (acc of accounts(); track acc.id) {
                <ion-select-option [value]="acc.id">
                  {{ acc.name }} ({{ bankLabel(acc.bankCode) }})
                </ion-select-option>
              }
            </ion-select>
          </ion-item>
          <ion-item>
            <ion-select label="Formato" labelPlacement="stacked" [(ngModel)]="selectedFormat">
              <ion-select-option value="CSV">CSV (plantilla común)</ion-select-option>
              <ion-select-option value="PDF_NEQUI">PDF Nequi</ion-select-option>
              <ion-select-option value="PDF_NU">PDF Nu</ion-select-option>
              <ion-select-option value="PDF_CAJA_SOCIAL">PDF Banco Caja Social</ion-select-option>
              <ion-select-option value="XLSX">Excel XLSX (prioridad media)</ion-select-option>
            </ion-select>
          </ion-item>
          <ion-note class="template-note">
            Plantilla CSV: <code>date,description,amount,direction,type,reference</code>
          </ion-note>
          <input
            type="file"
            class="file-input"
            accept=".csv,.pdf,.xlsx"
            (change)="onFileSelected($event)"
          />
          @if (statusMessage()) {
            <p class="status-msg">{{ statusMessage() }}</p>
          }
          <ion-button
            expand="block"
            class="ion-margin-top"
            [disabled]="!selectedAccountId || !contentBase64"
            (click)="runPreview()"
          >
            Analizar archivo
          </ion-button>
        </ion-card-content>
      </ion-card>

      @if (preview(); as p) {
        <ion-card [color]="!p.supported || p.alreadyImported ? 'warning' : undefined">
          <ion-card-header>
            <ion-card-title>Vista previa: {{ p.fileName }}</ion-card-title>
          </ion-card-header>
          <ion-card-content>
            @if (p.errorMessage) {
              <p>{{ p.errorMessage }}</p>
            } @else {
              <p>Encontrados: <strong>{{ p.totalFound }}</strong></p>
              <p>Nuevos: <strong>{{ p.newCount }}</strong> · Duplicados: <strong>{{ p.duplicateCount }}</strong> · Pendientes: <strong>{{ p.pendingCount }}</strong></p>
              <p>Ingresos nuevos: <strong>{{ formatCopMinor(p.newIncomeMinor) }}</strong></p>
              <p>Gastos nuevos: <strong>{{ formatCopMinor(p.newExpenseMinor) }}</strong></p>
              <ion-button expand="block" color="primary" class="ion-margin-top" (click)="confirmImport()">
                Confirmar importación atómica
              </ion-button>
            }
          </ion-card-content>
        </ion-card>
      }

      <ion-card>
        <ion-card-header>
          <ion-card-title>Historial de importaciones</ion-card-title>
        </ion-card-header>
        <ion-card-content>
          @if (history().length === 0) {
            <p class="empty">Sin importaciones registradas.</p>
          } @else {
            <ion-list lines="full">
              @for (item of history(); track item.id) {
                <ion-item>
                  <ion-label>
                    <h3>{{ item.fileName }}</h3>
                    <p>{{ item.fileFormat }} · {{ item.importedCount }} movimientos</p>
                    <ion-note>{{ formatBogotaDateTime(item.createdAt) }}</ion-note>
                  </ion-label>
                  <ion-badge slot="end" color="success">{{ item.status }}</ion-badge>
                </ion-item>
              }
            </ion-list>
          }
        </ion-card-content>
      </ion-card>
    </ion-content>
  `,
  styles: [
    `
      .file-input {
        display: block;
        margin-top: 14px;
        width: 100%;
      }
      .template-note {
        display: block;
        margin-top: 10px;
      }
      .status-msg {
        margin-top: 10px;
        font-size: 0.9rem;
        color: var(--ion-color-primary);
      }
      .empty {
        text-align: center;
        color: var(--ion-color-medium);
      }
    `,
  ],
})
export class ImportsPage implements OnInit {
  private readonly bridge = inject(FinanceBridgeService);

  readonly accounts = signal<Account[]>([]);
  readonly history = signal<ImportHistoryRecord[]>([]);
  readonly preview = signal<StatementImportPreview | null>(null);
  readonly statusMessage = signal<string | null>(null);

  selectedAccountId = '';
  selectedFormat: StatementFormat = 'CSV';
  fileName = '';
  contentBase64 = '';

  readonly bankLabel = bankLabel;
  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDateTime = formatBogotaDateTime;

  async ngOnInit(): Promise<void> {
    await this.bridge.initialize();
    const [accounts, history] = await Promise.all([
      this.bridge.getAccounts(false),
      this.bridge.getImportHistory(),
    ]);
    this.accounts.set(accounts);
    this.selectedAccountId = accounts[0]?.id ?? '';
    this.history.set(history);
  }

  async onFileSelected(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;
    this.fileName = file.name;
    const buffer = await file.arrayBuffer();
    const bytes = new Uint8Array(buffer);
    let binary = '';
    for (let i = 0; i < bytes.length; i++) {
      binary += String.fromCharCode(bytes[i]);
    }
    this.contentBase64 = btoa(binary);
    this.preview.set(null);
    this.statusMessage.set(`Archivo seleccionado: ${file.name}`);
  }

  async runPreview(): Promise<void> {
    this.statusMessage.set(null);
    const result = await this.bridge.previewStatementImport({
      accountId: this.selectedAccountId,
      fileName: this.fileName,
      format: this.selectedFormat,
      contentBase64: this.contentBase64,
    });
    this.preview.set(result);
  }

  async confirmImport(): Promise<void> {
    const record = await this.bridge.confirmStatementImport({
      accountId: this.selectedAccountId,
      fileName: this.fileName,
      format: this.selectedFormat,
      contentBase64: this.contentBase64,
    });
    this.statusMessage.set(`Importación completada: ${record.importedCount} movimientos.`);
    this.preview.set(null);
    this.history.set(await this.bridge.getImportHistory());
  }
}
