import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import {
  IonBackButton,
  IonBadge,
  IonButton,
  IonButtons,
  IonCard,
  IonCardContent,
  IonContent,
  IonHeader,
  IonItem,
  IonLabel,
  IonList,
  IonNote,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { Subscription } from 'rxjs';
import { SuggestedTransfer } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { formatBogotaDate, formatCopMinor } from '../../shared/utils/format.utils';

@Component({
  selector: 'app-transfers',
  standalone: true,
  imports: [
    CommonModule,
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
    IonBadge,
    IonNote,
    IonButton,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-buttons slot="start">
          <ion-back-button defaultHref="/tabs/settings"></ion-back-button>
        </ion-buttons>
        <ion-title>Transferencias propias</ion-title>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <ion-card>
        <ion-card-content>
          Las transferencias entre tus propias cuentas y los pagos de tarjeta desde cuentas propias
          no duplican ingresos ni gastos reales.
        </ion-card-content>
      </ion-card>

      @if (transfers().length === 0) {
        <ion-card>
          <ion-card-content class="empty">
            No se encontraron transferencias propias sugeridas.
          </ion-card-content>
        </ion-card>
      } @else {
        <ion-list lines="full">
          @for (t of transfers(); track t.id) {
            <ion-item>
              <ion-label>
                <h2>{{ t.debitAccountName }} → {{ t.creditAccountName }}</h2>
                <p>
                  {{ formatCopMinor(t.amountMinor) }} · {{ formatBogotaDate(t.transactionAt) }}
                </p>
                <ion-note>
                  @if (t.isCreditCardPayment) {
                    Pago de tarjeta ·
                  }
                  Confianza: {{ t.confidence === 'HIGH' ? 'Alta' : 'Sugerida' }}
                </ion-note>
              </ion-label>
              <div slot="end" class="actions">
                @if (t.status === 'SUGGESTED') {
                  <ion-button size="small" color="success" (click)="confirm(t.id)">Confirmar</ion-button>
                  <ion-button size="small" fill="outline" color="medium" (click)="dismiss(t.id)">Descartar</ion-button>
                } @else {
                  <ion-badge [color]="t.status === 'CONFIRMED' ? 'success' : 'medium'">
                    {{ t.status === 'CONFIRMED' ? 'Confirmada' : 'Descartada' }}
                  </ion-badge>
                }
              </div>
            </ion-item>
          }
        </ion-list>
      }
    </ion-content>
  `,
  styles: [
    `
      .empty {
        text-align: center;
        color: var(--ion-color-medium);
      }
      .actions {
        display: flex;
        flex-direction: column;
        gap: 4px;
      }
    `,
  ],
})
export class TransfersPage implements OnInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private sub?: Subscription;

  readonly transfers = signal<SuggestedTransfer[]>([]);
  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDate = formatBogotaDate;

  async ngOnInit(): Promise<void> {
    await this.bridge.initialize();
    this.sub = this.bridge.transactionsChanged$.subscribe(() => void this.load());
    await this.load();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  async load(): Promise<void> {
    this.transfers.set(await this.bridge.getSuggestedTransfers());
  }

  async confirm(id: string): Promise<void> {
    await this.bridge.confirmTransfer(id);
    await this.load();
  }

  async dismiss(id: string): Promise<void> {
    await this.bridge.dismissTransfer(id);
    await this.load();
  }
}
