import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import {
  AlertController,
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
  ToastController,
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
          <ion-back-button [defaultHref]="returnTo()"></ion-back-button>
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
                      <ion-button
                        size="small"
                        color="success"
                        [disabled]="savingId() === t.id"
                        (click)="requestConfirm(t)"
                      >
                        Confirmar
                      </ion-button>
                      <ion-button
                        size="small"
                        fill="outline"
                        color="medium"
                        [disabled]="savingId() === t.id"
                        (click)="requestDismiss(t)"
                      >
                        Descartar
                      </ion-button>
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
  private readonly route = inject(ActivatedRoute);
  private readonly alertCtrl = inject(AlertController);
  private readonly toastCtrl = inject(ToastController);
  private sub?: Subscription;
  private routeSub?: Subscription;

  readonly returnTo = signal<string>('/tabs/settings');
  readonly transfers = signal<SuggestedTransfer[]>([]);
  readonly savingId = signal<string | null>(null);
  readonly formatCopMinor = formatCopMinor;
  readonly formatBogotaDate = formatBogotaDate;

  constructor() {
    addIcons({ informationCircleOutline, swapHorizontalOutline });
  }

  async ngOnInit(): Promise<void> {
    await this.bridge.initialize();
    this.routeSub = this.route.queryParamMap.subscribe((params) => {
      const rawReturnTo = params.get('returnTo');
      if (rawReturnTo && rawReturnTo.startsWith('/') && !rawReturnTo.startsWith('//')) {
        this.returnTo.set(rawReturnTo);
      }
    });
    this.sub = this.bridge.transactionsChanged$.subscribe(() => void this.load());
    await this.load();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
    this.routeSub?.unsubscribe();
  }

  async load(): Promise<void> {
    this.transfers.set(await this.bridge.getSuggestedTransfers());
  }

  async requestConfirm(t: SuggestedTransfer): Promise<void> {
    if (this.savingId()) return;
    const alert = await this.alertCtrl.create({
      header: 'Confirmar transferencia',
      message: `¿Confirmar "${t.debitAccountName} → ${t.creditAccountName}" por ${formatCopMinor(t.amountMinor)} como transferencia propia?`,
      buttons: [
        { text: 'Cancelar', role: 'cancel' },
        { text: 'Confirmar', handler: () => void this.confirm(t.id) },
      ],
    });
    await alert.present();
  }

  async requestDismiss(t: SuggestedTransfer): Promise<void> {
    if (this.savingId()) return;
    const alert = await this.alertCtrl.create({
      header: 'Descartar sugerencia',
      message: `¿Descartar la sugerencia "${t.debitAccountName} → ${t.creditAccountName}" (${formatCopMinor(t.amountMinor)})?`,
      buttons: [
        { text: 'Cancelar', role: 'cancel' },
        { text: 'Descartar', role: 'destructive', handler: () => void this.dismiss(t.id) },
      ],
    });
    await alert.present();
  }

  async confirm(id: string): Promise<void> {
    if (this.savingId()) return;
    try {
      this.savingId.set(id);
      await this.bridge.confirmTransfer(id);
      await this.load();
      await this.showToast('Transferencia confirmada', 'success');
    } catch (err) {
      await this.showToast(
        err instanceof Error ? err.message : 'Error confirmando transferencia',
        'danger',
      );
    } finally {
      this.savingId.set(null);
    }
  }

  async dismiss(id: string): Promise<void> {
    if (this.savingId()) return;
    try {
      this.savingId.set(id);
      await this.bridge.dismissTransfer(id);
      await this.load();
      await this.showToast('Sugerencia descartada', 'medium');
    } catch (err) {
      await this.showToast(
        err instanceof Error ? err.message : 'Error descartando sugerencia',
        'danger',
      );
    } finally {
      this.savingId.set(null);
    }
  }

  private async showToast(message: string, color: string): Promise<void> {
    const toast = await this.toastCtrl.create({ message, duration: 2500, color });
    await toast.present();
  }
}
