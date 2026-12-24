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
import { Router, RouterLink } from '@angular/router';
import {
  IonBadge,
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
  IonPopover,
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
  Plugin,
  Tooltip,
} from 'chart.js';
import { addIcons } from 'ionicons';
import {
  chevronBackOutline,
  chevronForwardOutline,
  informationCircleOutline,
  notificationsOutline,
  pieChartOutline,
  walletOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import { DashboardSummary } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { EmptyStateComponent } from '../../shared/components/empty-state.component';
import {
  accountTypeLabel,
  bankShortCode,
  bogotaCurrentYearMonth,
  formatAccountLabel,
  formatCompactCop,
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
    EmptyStateComponent,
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
    IonList,
    IonItem,
    IonLabel,
    IonBadge,
    IonPopover,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-title>Resumen</ion-title>
        <ion-buttons slot="end">
          <ion-button
            routerLink="/pending"
            [queryParams]="{ returnTo: '/tabs/dashboard' }"
            aria-label="Bandeja de pendientes"
            class="bell-btn"
          >
            <ion-icon slot="icon-only" name="notifications-outline"></ion-icon>
            @if (openPendingCount() > 0) {
              <ion-badge color="warning" class="bell-badge tabular-nums" data-testid="pending-bell-badge">
                {{ openPendingCount() }}
              </ion-badge>
            }
          </ion-button>
        </ion-buttons>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <div class="page-wrap">
        <div class="period-row">
          <div class="period-pill">
            <ion-button fill="clear" class="period-btn" (click)="shiftMonth(-1)" aria-label="Mes anterior">
              <ion-icon slot="icon-only" name="chevron-back-outline"></ion-icon>
            </ion-button>
            <strong class="period-text">{{ periodLabel() }}</strong>
            <ion-button
              fill="clear"
              class="period-btn"
              [disabled]="isCurrentMonth()"
              (click)="shiftMonth(1)"
              aria-label="Mes siguiente"
            >
              <ion-icon slot="icon-only" name="chevron-forward-outline"></ion-icon>
            </ion-button>
          </div>
          @if (!isCurrentMonth()) {
            <ion-button
              fill="clear"
              size="small"
              class="today-btn"
              (click)="resetToCurrentMonth()"
            >
              Mes actual
            </ion-button>
          }
        </div>

        @if (summary(); as s) {
          <div class="hero-card">
            <div class="hero-top">
              <span class="hero-label">Dinero disponible registrado</span>
              <span class="hero-badge-row">
                <span class="hero-pill">Saldo registrado</span>
                <button
                  type="button"
                  id="balance-info-trigger"
                  class="info-icon-btn"
                  aria-label="Acerca del saldo registrado"
                >
                  <ion-icon name="information-circle-outline"></ion-icon>
                </button>
              </span>
            </div>
            <h1 class="hero-amount tabular-nums">{{ formatCopMinor(s.availableCashMinor) }}</h1>
            <ion-popover trigger="balance-info-trigger" triggerAction="click">
              <ng-template>
                <div class="popover-body">
                  No es saldo bancario en tiempo real. Se calcula a partir de tus saldos iniciales
                  y movimientos confirmados.
                </div>
              </ng-template>
            </ion-popover>
          </div>

          <!-- Block 1: 2x2 KPI Grid -->
          <div class="kpi-grid">
            <div
              class="kpi-tile clickable"
              role="button"
              tabindex="0"
              (click)="navigateToTransactions({ type: 'INCOME' })"
              (keydown.enter)="navigateToTransactions({ type: 'INCOME' })"
            >
              <span class="kpi-label">Ingresos</span>
              <strong class="kpi-value income tabular-nums">{{ formatCopMinor(s.incomeMinor) }}</strong>
            </div>
            <div
              class="kpi-tile clickable"
              role="button"
              tabindex="0"
              (click)="navigateToTransactions({ type: 'EXPENSE' })"
              (keydown.enter)="navigateToTransactions({ type: 'EXPENSE' })"
            >
              <span class="kpi-label">Gastos netos</span>
              <strong class="kpi-value expense tabular-nums">{{ formatCopMinor(s.expenseMinor) }}</strong>
            </div>
            <div class="kpi-tile">
              <div class="kpi-head">
                <span class="kpi-label">Flujo neto</span>
                <span class="pill-badge primary tabular-nums">
                  {{ s.savingsRatePercent.toFixed(0) }}% ahorro
                </span>
              </div>
              <strong class="kpi-value tabular-nums">{{ formatCopMinor(s.netFlowMinor) }}</strong>
            </div>
            <div class="kpi-tile">
              <span class="kpi-label">Deuda de tarjetas</span>
              <strong class="kpi-value expense tabular-nums">{{ formatCopMinor(s.totalDebtMinor) }}</strong>
            </div>
          </div>

          <!-- Block 2: Consolidated 3-column summary card -->
          <div class="networth-card">
            <div class="nw-col">
              <span class="kpi-label">Activos</span>
              <strong class="nw-value tabular-nums">{{ formatCopMinor(s.assetsMinor) }}</strong>
            </div>
            <div class="nw-divider"></div>
            <div class="nw-col">
              <span class="kpi-label">Pasivos</span>
              <strong class="nw-value tabular-nums">{{ formatCopMinor(s.liabilitiesMinor) }}</strong>
            </div>
            <div class="nw-divider"></div>
            <div class="nw-col">
              <span class="kpi-label">Patrimonio</span>
              <strong class="nw-value tabular-nums">{{ formatCopMinor(s.netWorthMinor) }}</strong>
            </div>
          </div>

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
                <app-empty-state
                  icon="pie-chart-outline"
                  title="Sin gastos en este mes"
                  description="Los gastos confirmados aparecerán distribuidos por categoría."
                ></app-empty-state>
              } @else {
                <div class="chart-box doughnut-box">
                  <canvas #doughnutCanvas></canvas>
                </div>
                <ion-list lines="full" class="legend-list">
                  @for (cat of s.expensesByCategory; track cat.categoryId) {
                    <ion-item button [detail]="true" (click)="navigateToCategory(cat.categoryId)">
                      <span class="color-dot" [style.background]="cat.color" slot="start"></span>
                      <ion-label>
                        <h3>{{ cat.categoryName }}</h3>
                        <p class="tabular-nums">{{ categoryPercent(cat.amountMinor, s.expenseMinor) }}%</p>
                      </ion-label>
                      <strong slot="end" class="tabular-nums legend-amount">
                        {{ formatCopMinor(cat.amountMinor) }}
                      </strong>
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
            <ion-card-content class="ion-no-padding">
              @if (s.accounts.length === 0) {
                <app-empty-state
                  icon="wallet-outline"
                  title="Sin cuentas creadas"
                  description="Agrega tus cuentas bancarias para ver sus saldos aquí."
                  actionLabel="Ir a Cuentas"
                  (actionClick)="navigateToAccounts()"
                ></app-empty-state>
              } @else {
                <ion-list lines="full" class="accounts-mini-list">
                  @for (acc of s.accounts; track acc.id) {
                    <ion-item button [detail]="true" (click)="navigateToTransactions({ accountId: acc.id })">
                      <div class="bank-avatar sm" [attr.data-bank]="acc.bankCode" slot="start">
                        {{ bankShortCode(acc.bankCode) }}
                      </div>
                      <ion-label>
                        <h3>{{ formatAccountLabel(acc.name, acc.bankCode) }}</h3>
                        <p>{{ accountTypeLabel(acc.type) }}</p>
                      </ion-label>
                      <strong
                        slot="end"
                        class="tabular-nums acc-val"
                        [class.expense]="acc.type === 'CREDIT_CARD'"
                      >
                        {{ formatCopMinor(acc.currentBalanceMinor) }}
                      </strong>
                    </ion-item>
                  }
                </ion-list>
              }
            </ion-card-content>
          </ion-card>
        }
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
      .bell-btn {
        position: relative;
      }
      .bell-badge {
        position: absolute;
        top: 2px;
        right: 2px;
        font-size: 10px;
        min-width: 16px;
        height: 16px;
        line-height: 16px;
        padding: 0 4px;
        border-radius: 999px;
      }
      .period-row {
        display: flex;
        align-items: center;
        gap: 8px;
        margin-bottom: 12px;
      }
      .period-pill {
        flex: 1;
        display: flex;
        align-items: center;
        justify-content: space-between;
        background: var(--app-surface);
        border: 1px solid var(--app-border-subtle);
        border-radius: 999px;
        padding: 2px 4px;
      }
      .today-btn {
        --padding-start: 8px;
        --padding-end: 8px;
        margin: 0;
        flex-shrink: 0;
        font-size: 12px;
        font-weight: 600;
      }
      .period-btn {
        --padding-start: 0;
        --padding-end: 0;
        width: 40px;
        height: 40px;
        margin: 0;
        color: var(--ion-text-color);
      }
      .period-text {
        font-size: 14px;
        font-weight: 600;
        text-transform: capitalize;
      }
      .hero-card {
        background: var(--app-hero-gradient);
        color: #ffffff;
        border-radius: 20px;
        padding: 20px 18px;
        margin-bottom: 12px;
      }
      .hero-top {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
        flex-wrap: wrap;
      }
      .hero-label {
        font-size: 13px;
        opacity: 0.92;
      }
      .hero-badge-row {
        display: inline-flex;
        align-items: center;
        gap: 4px;
      }
      .hero-pill {
        font-size: 11px;
        font-weight: 600;
        background: rgba(255, 255, 255, 0.18);
        padding: 3px 8px;
        border-radius: 999px;
      }
      .info-icon-btn {
        background: transparent;
        border: 0;
        color: #ffffff;
        display: inline-flex;
        padding: 2px;
        font-size: 18px;
      }
      .popover-body {
        padding: 12px 14px;
        font-size: 13px;
        line-height: 1.45;
        color: var(--ion-text-color);
      }
      .hero-amount {
        margin: 10px 0 0;
        font-size: 34px;
        font-weight: 800;
        letter-spacing: -0.02em;
        line-height: 1.1;
      }
      .kpi-grid {
        display: grid;
        grid-template-columns: repeat(2, minmax(0, 1fr));
        gap: 10px;
        margin-bottom: 12px;
      }
      .kpi-tile {
        background: var(--app-surface);
        border: 1px solid var(--app-border-subtle);
        border-radius: 16px;
        padding: 14px;
        display: flex;
        flex-direction: column;
        gap: 6px;
        min-width: 0;
      }
      .kpi-tile.clickable {
        cursor: pointer;
        transition: opacity 0.15s ease;
      }
      .kpi-tile.clickable:active {
        opacity: 0.72;
      }
      .kpi-head {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 4px;
      }
      .kpi-label {
        font-size: 12px;
        color: var(--app-text-secondary);
        font-weight: 500;
      }
      .kpi-value {
        font-size: 17px;
        font-weight: 700;
        color: var(--ion-text-color);
        overflow-wrap: anywhere;
      }
      .income {
        color: var(--app-income);
      }
      .expense {
        color: var(--app-expense);
      }
      .networth-card {
        display: flex;
        align-items: stretch;
        background: var(--app-surface);
        border: 1px solid var(--app-border-subtle);
        border-radius: 16px;
        padding: 14px 8px;
        margin-bottom: 12px;
      }
      .nw-col {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
        align-items: center;
        text-align: center;
        gap: 4px;
        padding: 0 4px;
      }
      .nw-divider {
        width: 1px;
        background: var(--app-border-subtle);
      }
      .nw-value {
        font-size: 13.5px;
        font-weight: 700;
        color: var(--ion-text-color);
        overflow-wrap: anywhere;
      }
      .chart-box {
        position: relative;
        height: 215px;
        width: 100%;
      }
      .doughnut-box {
        height: 205px;
        margin-bottom: 8px;
      }
      .color-dot {
        width: 10px;
        height: 10px;
        border-radius: 50%;
        flex-shrink: 0;
      }
      .legend-list ion-item:last-child,
      .accounts-mini-list ion-item:last-child {
        --border-width: 0;
      }
      .legend-amount,
      .acc-val {
        font-size: 14px;
        font-weight: 700;
      }
    `,
  ],
})
export class DashboardPage implements OnInit, AfterViewInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private readonly router = inject(Router);
  private sub?: Subscription;
  private barChart?: Chart;
  private doughnutChart?: Chart;

  @ViewChild('barCanvas') barCanvas?: ElementRef<HTMLCanvasElement>;
  @ViewChild('doughnutCanvas') doughnutCanvas?: ElementRef<HTMLCanvasElement>;

  private readonly initialBogota = bogotaCurrentYearMonth();
  readonly selectedYear = signal(this.initialBogota.year);
  readonly selectedMonth = signal(this.initialBogota.month);
  readonly summary = signal<DashboardSummary | null>(null);
  readonly openPendingCount = signal<number>(0);

  readonly formatCopMinor = formatCopMinor;
  readonly formatAccountLabel = formatAccountLabel;
  readonly accountTypeLabel = accountTypeLabel;
  readonly bankShortCode = bankShortCode;

  constructor() {
    addIcons({
      chevronBackOutline,
      chevronForwardOutline,
      notificationsOutline,
      informationCircleOutline,
      pieChartOutline,
      walletOutline,
    });
  }

  periodLabel(): string {
    const d = new Date(Date.UTC(this.selectedYear(), this.selectedMonth(), 15));
    return d.toLocaleString('es-CO', {
      month: 'long',
      year: 'numeric',
      timeZone: 'America/Bogota',
    });
  }

  categoryPercent(amountMinor: number, totalExpenseMinor: number): number {
    if (totalExpenseMinor <= 0) return 0;
    return Math.round((amountMinor * 100) / totalExpenseMinor);
  }

  isCurrentMonth(): boolean {
    const current = bogotaCurrentYearMonth();
    return (
      this.selectedYear() === current.year &&
      this.selectedMonth() === current.month
    );
  }

  async resetToCurrentMonth(): Promise<void> {
    const current = bogotaCurrentYearMonth();
    this.selectedYear.set(current.year);
    this.selectedMonth.set(current.month);
    await this.loadDashboard();
  }

  navigateToAccounts(): void {
    void this.router.navigate(['/tabs/accounts']);
  }

  navigateToTransactions(params: { type?: string; accountId?: string; categoryId?: string }): void {
    void this.router.navigate(['/tabs/transactions'], {
      queryParams: { ...params, resetFilters: '1' },
    });
  }

  navigateToCategory(categoryId: string): void {
    if (categoryId === 'uncategorized') {
      this.navigateToTransactions({ type: 'EXPENSE' });
      return;
    }
    this.navigateToTransactions({ categoryId });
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
    const current = bogotaCurrentYearMonth();
    const maxIndex = current.year * 12 + current.month;
    const nextIndex = this.selectedYear() * 12 + this.selectedMonth() + delta;
    if (delta > 0 && nextIndex > maxIndex) return;
    const d = new Date(Date.UTC(this.selectedYear(), this.selectedMonth() + delta, 1));
    this.selectedYear.set(d.getUTCFullYear());
    this.selectedMonth.set(d.getUTCMonth());
    await this.loadDashboard();
  }

  async loadDashboard(): Promise<void> {
    const bounds = monthBoundsUtc(this.selectedYear(), this.selectedMonth());
    const [data, pendingCount] = await Promise.all([
      this.bridge.getDashboard(bounds),
      this.bridge.getOpenPendingCount(),
    ]);
    // Distinct colors for "Sin categoría" (#9CA3AF) vs "Otros gastos" (#6366F1).
    const normalizedCategories = data.expensesByCategory.map((c) => {
      if (c.categoryId === 'uncategorized') {
        return { ...c, color: '#9CA3AF' };
      }
      if (c.categoryId === 'exp-otros' || c.categoryName.toLowerCase() === 'otros gastos') {
        return { ...c, color: '#6366F1' };
      }
      return c;
    });
    this.summary.set({ ...data, expensesByCategory: normalizedCategories });
    this.openPendingCount.set(pendingCount);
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
                borderRadius: 6,
                borderSkipped: 'bottom',
              },
              {
                label: 'Gastos',
                data: data.monthlyComparison.map((m) => m.expenseMinor / 100),
                backgroundColor: '#dc2626',
                borderRadius: 6,
                borderSkipped: 'bottom',
              },
            ],
          },
          options: {
            responsive: true,
            maintainAspectRatio: false,
            scales: {
              x: {
                grid: { display: false },
              },
              y: {
                grid: { color: 'rgba(156, 163, 175, 0.2)' },
                ticks: {
                  callback: (value) => formatCompactCop(Number(value)),
                },
              },
            },
            plugins: {
              legend: { position: 'bottom' },
            },
          },
        });
      }
    }

    if (this.doughnutCanvas?.nativeElement && data.expensesByCategory.length > 0) {
      const ctx = this.doughnutCanvas.nativeElement.getContext('2d');
      if (ctx) {
        this.doughnutChart?.destroy();
        const totalLabel = formatCopMinor(data.expenseMinor);
        const centerTextPlugin: Plugin<'doughnut'> = {
          id: 'centerTotalText',
          afterDraw(chart) {
            const { width, height, ctx: drawCtx } = chart;
            drawCtx.save();
            const isDark =
              typeof document !== 'undefined' &&
              document.documentElement.classList.contains('ion-palette-dark');
            drawCtx.textAlign = 'center';
            drawCtx.textBaseline = 'middle';
            drawCtx.fillStyle = isDark ? '#9ca3af' : '#6b7280';
            drawCtx.font = '500 11px -apple-system, BlinkMacSystemFont, sans-serif';
            drawCtx.fillText('Total gastos', width / 2, height / 2 - 11);
            drawCtx.fillStyle = isDark ? '#f3f4f6' : '#111827';
            drawCtx.font = '700 16px -apple-system, BlinkMacSystemFont, sans-serif';
            drawCtx.fillText(totalLabel, width / 2, height / 2 + 10);
            drawCtx.restore();
          },
        };

        this.doughnutChart = new Chart(ctx, {
          type: 'doughnut',
          data: {
            labels: data.expensesByCategory.map((c) => c.categoryName),
            datasets: [
              {
                data: data.expensesByCategory.map((c) => c.amountMinor / 100),
                backgroundColor: data.expensesByCategory.map((c) => c.color),
                borderWidth: 2,
                borderColor: 'transparent',
              },
            ],
          },
          options: {
            responsive: true,
            maintainAspectRatio: false,
            cutout: '72%',
            plugins: { legend: { display: false } },
          },
          plugins: [centerTextPlugin],
        });
      }
    } else if (this.doughnutChart) {
      this.doughnutChart.destroy();
      this.doughnutChart = undefined;
    }
  }
}
