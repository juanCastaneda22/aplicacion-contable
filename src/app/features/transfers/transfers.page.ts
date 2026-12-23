import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import {
  IonBackButton,
  IonButton,
  IonButtons,
  IonContent,
  IonHeader,
  IonIcon,
  IonItem,
  IonLabel,
  IonList,
  IonNote,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import { informationCircleOutline, swapHorizontalOutline } from 'ionicons/icons';
import { Subscription } from 'rxjs';
import { SuggestedTransfer } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { EmptyStateComponent } from '../../shared/components/empty-state.component';
import { formatBogotaDate, formatCopMinor } from '../../shared/utils/format.utils';

@Component({
  selector: 'app-transfers',
  standalone: true,
  imports: [
    CommonModule,
    EmptyStateComponent,
    IonHeader,
    IonToolbar,
    IonButtons,
    IonBackButton,
    IonTitle,
    IonContent,
    IonList,
    IonItem,
    IonLabel,
    IonNote,
    IonButton,
    IonIcon,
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
      <div class="page-wrap">
        <div class="info-banner">
          <ion-icon name="information-circle-outline"></ion-icon>
          <span>
            Las transferencias entre tus propias cuentas y los pagos de tarjeta desde cuentas propias
            no duplican ingresos ni gastos reales.
          </span>
        </div>

        <div class="grouped-card">
          @if (transfers().length === 0) {
            <app-empty-state
              icon="swap-horizontal-outline"
              title="Sin transferencias sugeridas"
              description="Cuando registres una salida y una entrada del mismo valor en cuentas distintas en fechas cercanas, aparecerán aquí."
            ></app-empty-state>
          } @else {
            <ion-list lines="full">
              @for (t of transfers(); track t.id) {
                <ion-item>
                  <ion-label>
                    <h3>{{ t.debitAccountName }} → {{ t.creditAccountName }}</h3>
                    <p class="tabular-nums">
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
                      <span class="pill-badge" [class.income]="t.status === 'CONFIRMED'">
                        {{ t.status === 'CONFIRMED' ? 'Confirmada' : 'Descartada' }}
                      </span>
                    }
                  </div>
                </ion-item>
              }
            </ion-list>
          }
        </div>
      </div>
    </ion-content>
  `,
  styles: [
    `
      .page-wrap {
        max-width: 600px;
        margin: 0 auto;
        padding-bottom: 24px;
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

  constructor() {
    addIcons({ informationCircleOutline, swapHorizontalOutline });
  }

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
