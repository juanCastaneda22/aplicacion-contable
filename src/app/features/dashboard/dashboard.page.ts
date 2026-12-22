import { CommonModule } from '@angular/common';
import {
  AfterViewInit,
  Component,
  ElementRef,
  OnDestroy,
  OnInit,
  ViewChild,
  inject,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  IonBadge,
  IonButton,
  IonButtons,
  IonCard,
  IonCardContent,
  IonCardHeader,
  IonCardTitle,
  IonCol,
  IonContent,
  IonGrid,
  IonHeader,
  IonIcon,
  IonItem,
  IonLabel,
  IonList,
  IonNote,
  IonRow,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import {
  ArcElement,
  BarController,
  BarElement,
  CategoryScale,
  Chart,
  DoughnutController,
  Legend,
  LinearScale,
  Tooltip,
} from 'chart.js';
import { addIcons } from 'ionicons';
import { chevronBackOutline, chevronForwardOutline, notificationsOutline } from 'ionicons/icons';
import { Subscription } from 'rxjs';
import { DashboardSummary } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import {
  accountTypeLabel,
  bankLabel,
  formatCopMinor,
  monthBoundsUtc,
} from '../../shared/utils/format.utils';

Chart.register(
  BarController,
  BarElement,
  DoughnutController,
  ArcElement,
  CategoryScale,
  LinearScale,
  Tooltip,
  Legend,
);

@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    RouterLink,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonButtons,
    IonButton,
    IonIcon,
    IonContent,
    IonCard,
    IonCardHeader,
    IonCardTitle,
    IonCardContent,
    IonGrid,
    IonRow,
    IonCol,
    IonList,
    IonItem,
    IonLabel,
    IonBadge,
    IonNote,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-title>Finanzas personales</ion-title>
        <ion-buttons slot="end">
          <ion-button routerLink="/onboarding" aria-label="Ajustes de notificaciones">
            <ion-icon slot="icon-only" name="notifications-outline"></ion-icon>
          </ion-button>
        </ion-buttons>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <div class="period-bar">
        <ion-button fill="clear" size="small" (click)="shiftMonth(-1)">
          <ion-icon slot="icon-only" name="chevron-back-outline"></ion-icon>
        </ion-button>
        <strong>{{ periodLabel() }}</strong>
        <ion-button fill="clear" size="small" (click)="shiftMonth(1)">
          <ion-icon slot="icon-only" name="chevron-forward-outline"></ion-icon>
        </ion-button>
      </div>

      @if (summary(); as s) {
        <ion-card class="hero-card">
          <ion-card-content>
            <span class="label">Dinero disponible registrado</span>
            <h1 class="hero-amount">{{ formatCopMinor(s.availableCashMinor) }}</h1>
            <ion-note color="light">
              {{ s.balanceLabel }} · No es saldo bancario en tiempo real
            </ion-note>
          </ion-card-content>
        </ion-card>

        <ion-grid class="ion-no-padding">
          <ion-row>
            <ion-col size="6">
              <ion-card class="kpi-card">
                <ion-card-content>
                  <span class="label">Ingresos</span>
                  <strong class="income">{{ formatCopMinor(s.incomeMinor) }}</strong>
                </ion-card-content>
              </ion-card>
            </ion-col>
            <ion-col size="6">
              <ion-card class="kpi-card">
                <ion-card-content>
                  <span class="label">Gastos netos</span>
                  <strong class="expense">{{ formatCopMinor(s.expenseMinor) }}</strong>
                </ion-card-content>
              </ion-card>
            </ion-col>
          </ion-row>
          <ion-row>
            <ion-col size="6">
              <ion-card class="kpi-card">
                <ion-card-content>
                  <span class="label">Flujo neto</span>
                  <strong>{{ formatCopMinor(s.netFlowMinor) }}</strong>
                  <small>{{ s.savingsRatePercent.toFixed(1) }}% ahorro estimado</small>
                </ion-card-content>
              </ion-card>
            </ion-col>
            <ion-col size="6">
              <ion-card class="kpi-card">
                <ion-card-content>
                  <span class="label">Deuda de tarjetas</span>
                  <strong class="expense">{{ formatCopMinor(s.totalDebtMinor) }}</strong>
                  <small>Pasivos registrados</small>
                </ion-card-content>
              </ion-card>
            </ion-col>
          </ion-row>
          <ion-row>
            <ion-col size="4">
              <ion-card class="kpi-card compact">
                <ion-card-content>
                  <span class="label">Activos</span>
                  <strong>{{ formatCopMinor(s.assetsMinor) }}</strong>
                </ion-card-content>
              </ion-card>
            </ion-col>
            <ion-col size="4">
              <ion-card class="kpi-card compact">
                <ion-card-content>
                  <span class="label">Pasivos</span>
                  <strong>{{ formatCopMinor(s.liabilitiesMinor) }}</strong>
                </ion-card-content>
              </ion-card>
            </ion-col>
            <ion-col size="4">
              <ion-card class="kpi-card compact">
                <ion-card-content>
                  <span class="label">Patrimonio neto</span>
                  <strong>{{ formatCopMinor(s.netWorthMinor) }}</strong>
                </ion-card-content>
              </ion-card>
            </ion-col>
          </ion-row>
        </ion-grid>

        <ion-card>
          <ion-card-header>
            <ion-card-title>Ingresos frente a gastos</ion-card-title>
          </ion-card-header>
          <ion-card-content>
            <div class="chart-box">
              <canvas #barCanvas></canvas>
            </div>
          </ion-card-content>
        </ion-card>

        <ion-card>
          <ion-card-header>
            <ion-card-title>Gastos por categoría</ion-card-title>
          </ion-card-header>
          <ion-card-content>
            @if (s.expensesByCategory.length === 0) {
              <p class="empty-msg">Sin gastos confirmados en este periodo.</p>
            } @else {
              <div class="chart-box doughnut-box">
                <canvas #doughnutCanvas></canvas>
              </div>
              <ion-list lines="full">
                @for (cat of s.expensesByCategory; track cat.categoryId) {
                  <ion-item>
                    <span class="color-dot" [style.background]="cat.color" slot="start"></span>
                    <ion-label>{{ cat.categoryName }}</ion-label>
                    <strong slot="end">{{ formatCopMinor(cat.amountMinor) }}</strong>
                  </ion-item>
                }
              </ion-list>
            }
          </ion-card-content>
        </ion-card>

        <ion-card>
          <ion-card-header>
            <ion-card-title>Saldo por cuenta</ion-card-title>
          </ion-card-header>
          <ion-card-content>
            @if (s.accounts.length === 0) {
              <p class="empty-msg">Crea una cuenta en la pestaña Cuentas para ver su saldo registrado.</p>
            } @else {
              <ion-list lines="full">
                @for (acc of s.accounts; track acc.id) {
                  <ion-item>
                    <ion-label>
                      <h3>{{ acc.name }}</h3>
                      <p>{{ bankLabel(acc.bankCode) }} · {{ accountTypeLabel(acc.type) }}</p>
                    </ion-label>
                    <div slot="end" class="acc-balance">
                      <strong [class.expense]="acc.type === 'CREDIT_CARD'">
                        {{ formatCopMinor(acc.currentBalanceMinor) }}
                      </strong>
                      <ion-badge color="light">
                        {{ acc.type === 'CREDIT_CARD' ? 'Deuda' : 'Registrado' }}
                      </ion-badge>
                    </div>
                  </ion-item>
                }
              </ion-list>
            }
          </ion-card-content>
        </ion-card>
      }
    </ion-content>
  `,
  styles: [
    `
      .period-bar {
        display: flex;
        align-items: center;
        justify-content: space-between;
        margin-bottom: 8px;
      }
      .hero-card {
        background: var(--ion-color-primary);
        color: #fff;
        margin: 0 0 8px;
      }
      .hero-card .label {
        font-size: 0.85rem;
        opacity: 0.9;
      }
      .hero-amount {
        margin: 6px 0 4px;
        font-size: 1.9rem;
        font-weight: 700;
      }
      .kpi-card {
        margin: 4px;
      }
      .kpi-card .label {
        display: block;
        font-size: 0.75rem;
        color: var(--ion-color-medium);
      }
      .kpi-card strong {
        display: block;
        font-size: 1rem;
        margin-top: 2px;
      }
      .kpi-card small {
        display: block;
        font-size: 0.7rem;
        color: var(--ion-color-medium);
        margin-top: 2px;
      }
      .kpi-card.compact strong {
        font-size: 0.85rem;
      }
      .income {
        color: var(--ion-color-success);
      }
      .expense {
        color: var(--ion-color-danger);
      }
      .chart-box {
        position: relative;
        height: 210px;
        width: 100%;
      }
      .doughnut-box {
        height: 190px;
        margin-bottom: 8px;
      }
      .color-dot {
        width: 12px;
        height: 12px;
        border-radius: 50%;
      }
      .acc-balance {
        display: flex;
        flex-direction: column;
        align-items: flex-end;
        gap: 2px;
      }
      .empty-msg {
        text-align: center;
        color: var(--ion-color-medium);
      }
    `,
  ],
})
export class DashboardPage implements OnInit, AfterViewInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private sub?: Subscription;
  private barChart?: Chart;
  private doughnutChart?: Chart;

  @ViewChild('barCanvas') barCanvas?: ElementRef<HTMLCanvasElement>;
  @ViewChild('doughnutCanvas') doughnutCanvas?: ElementRef<HTMLCanvasElement>;

  private readonly now = new Date();
  readonly selectedYear = signal(this.now.getUTCFullYear());
  readonly selectedMonth = signal(this.now.getUTCMonth());
  readonly summary = signal<DashboardSummary | null>(null);

  readonly formatCopMinor = formatCopMinor;
  readonly bankLabel = bankLabel;
  readonly accountTypeLabel = accountTypeLabel;

  constructor() {
    addIcons({ chevronBackOutline, chevronForwardOutline, notificationsOutline });
  }

  periodLabel(): string {
    const d = new Date(Date.UTC(this.selectedYear(), this.selectedMonth(), 15));
    return d.toLocaleString('es-CO', {
      month: 'long',
      year: 'numeric',
      timeZone: 'America/Bogota',
    });
  }

  async ngOnInit(): Promise<void> {
    await this.bridge.initialize();
    this.sub = this.bridge.transactionsChanged$.subscribe(() => void this.loadDashboard());
    await this.loadDashboard();
  }

  ngAfterViewInit(): void {
    this.renderCharts();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
    this.barChart?.destroy();
    this.doughnutChart?.destroy();
  }

  async shiftMonth(delta: number): Promise<void> {
    const d = new Date(Date.UTC(this.selectedYear(), this.selectedMonth() + delta, 1));
    this.selectedYear.set(d.getUTCFullYear());
    this.selectedMonth.set(d.getUTCMonth());
    await this.loadDashboard();
  }

  async loadDashboard(): Promise<void> {
    const bounds = monthBoundsUtc(this.selectedYear(), this.selectedMonth());
    const data = await this.bridge.getDashboard(bounds);
    this.summary.set(data);
    // Defer chart update so Angular renders conditional canvas elements.
    setTimeout(() => this.renderCharts(), 0);
  }

  private renderCharts(): void {
    const data = this.summary();
    if (!data) return;

    if (this.barCanvas?.nativeElement) {
      const ctx = this.barCanvas.nativeElement.getContext('2d');
      if (ctx) {
        this.barChart?.destroy();
        this.barChart = new Chart(ctx, {
          type: 'bar',
          data: {
            labels: data.monthlyComparison.map((m) => m.label),
            datasets: [
              {
                label: 'Ingresos',
                data: data.monthlyComparison.map((m) => m.incomeMinor / 100),
                backgroundColor: '#15803d',
              },
              {
                label: 'Gastos',
                data: data.monthlyComparison.map((m) => m.expenseMinor / 100),
                backgroundColor: '#dc2626',
              },
            ],
          },
          options: {
            responsive: true,
            maintainAspectRatio: false,
            plugins: { legend: { position: 'bottom' } },
          },
        });
      }
    }

    if (this.doughnutCanvas?.nativeElement && data.expensesByCategory.length > 0) {
      const ctx = this.doughnutCanvas.nativeElement.getContext('2d');
      if (ctx) {
        this.doughnutChart?.destroy();
        this.doughnutChart = new Chart(ctx, {
          type: 'doughnut',
          data: {
            labels: data.expensesByCategory.map((c) => c.categoryName),
            datasets: [
              {
                data: data.expensesByCategory.map((c) => c.amountMinor / 100),
                backgroundColor: data.expensesByCategory.map((c) => c.color),
              },
            ],
          },
          options: {
            responsive: true,
            maintainAspectRatio: false,
            plugins: { legend: { display: false } },
          },
        });
      }
    } else if (this.doughnutChart) {
      this.doughnutChart.destroy();
      this.doughnutChart = undefined;
    }
  }
}
