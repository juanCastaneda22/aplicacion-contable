import { CommonModule } from '@angular/common';
import {
  AfterViewInit,
  Component,
  ElementRef,
  OnDestroy,
  OnInit,
  ViewChild,
  effect,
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
  addOutline,
  alertCircleOutline,
  chevronBackOutline,
  chevronDownOutline,
  chevronForwardOutline,
  chevronUpOutline,
  documentTextOutline,
  informationCircleOutline,
  notificationsOutline,
  pieChartOutline,
  refreshOutline,
  walletOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import { AnnualIncomeTaxSummary, DashboardSummary } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { ThemeService } from '../../core/services/theme.service';
import { EmptyStateComponent } from '../../shared/components/empty-state.component';
import {
  accountTypeLabel,
  bankShortCode,
  bogotaCurrentYearMonth,
  formatAccountLabel,
  formatCompactCop,
  formatCopMinor,
  monthBoundsUtc,
  toDateInputValue,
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

        @if (loadError(); as err) {
          <div class="error-banner" role="alert" data-testid="dashboard-error-banner">
            <div class="error-banner-text">
              <ion-icon name="alert-circle-outline"></ion-icon>
              <span>{{ err }}</span>
            </div>
            <ion-button size="small" fill="outline" (click)="loadDashboard()">
              <ion-icon slot="start" name="refresh-outline"></ion-icon>
              Reintentar
            </ion-button>
          </div>
        }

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
            @if (s.accounts.length > 0) {
              <div class="hero-actions">
                <button
                  type="button"
                  class="hero-action-btn"
                  (click)="openQuickCreateTransaction()"
                  aria-label="Registrar nuevo movimiento"
                  data-testid="hero-quick-tx-btn"
                >
                  <ion-icon name="add-outline"></ion-icon>
                  Registrar movimiento
                </button>
              </div>
            }
            <ion-popover trigger="balance-info-trigger" triggerAction="click">
              <ng-template>
                <div class="popover-body">
                  No es saldo bancario en tiempo real. Se calcula a partir de tus saldos iniciales
                  y movimientos confirmados.
                </div>
              </ng-template>
            </ion-popover>
          </div>

          @if (s.accounts.length === 0 && s.incomeMinor === 0 && s.expenseMinor === 0) {
            <ion-card class="welcome-card" data-testid="empty-dashboard-cta">
              <ion-card-header>
                <ion-card-title>Empieza registrando tu primera cuenta</ion-card-title>
              </ion-card-header>
              <ion-card-content>
                <p class="welcome-desc">
                  Agrega tus cuentas de Nequi, Nu o Banco Caja Social para consultar saldos,
                  registrar movimientos y activar sugerencias offline desde notificaciones.
                </p>
                <ion-button expand="block" color="primary" (click)="navigateToAccounts()">
                  <ion-icon slot="start" name="wallet-outline"></ion-icon>
                  Crear primera cuenta
                </ion-button>
                <ion-button
                  expand="block"
                  fill="outline"
                  class="ion-margin-top"
                  routerLink="/onboarding"
                  [queryParams]="{ returnTo: '/tabs/dashboard' }"
                >
                  <ion-icon slot="start" name="notifications-outline"></ion-icon>
                  Configurar captura automática
                </ion-button>
              </ion-card-content>
            </ion-card>
          } @else {
            <!-- Block 1: 2x2 KPI Grid -->
            <div class="kpi-grid">
              <div
                class="kpi-tile clickable"
                role="button"
                tabindex="0"
                (click)="navigateToPeriodTransactions({ type: 'INCOME' })"
                (keydown.enter)="navigateToPeriodTransactions({ type: 'INCOME' })"
              >
                <span class="kpi-label">Ingresos</span>
                <strong class="kpi-value income tabular-nums">{{ formatCopMinor(s.incomeMinor) }}</strong>
              </div>
              <div
                class="kpi-tile clickable"
                role="button"
                tabindex="0"
                (click)="navigateToPeriodTransactions({ type: 'EXPENSE' })"
                (keydown.enter)="navigateToPeriodTransactions({ type: 'EXPENSE' })"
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

            <!-- Annual Informative Tax Reference Bars (Topes de Renta · cierra 31 dic 23:59) -->
            @if (annualTaxSummary(); as tax) {
              <ion-card class="tax-card" data-testid="annual-tax-card">
                <ion-card-content>
                  <div class="tax-head">
                    <div class="tax-head-main">
                      <div class="tax-title-row">
                        <strong class="tax-title">
                          Topes de Renta {{ tax.taxYear }}
                        </strong>
                        <button
                          type="button"
                          id="tax-info-trigger"
                          class="info-icon-btn tax-info-btn"
                          data-testid="annual-tax-info-btn"
                          aria-label="Cómo funcionan los topes de renta"
                        >
                          <ion-icon name="information-circle-outline"></ion-icon>
                        </button>
                      </div>
                      <span class="tax-sub">
                        Referencia anual 1.400 UVT · cierra 31 dic 23:59
                      </span>
                    </div>
                  </div>

                  <ion-popover
                    trigger="tax-info-trigger"
                    triggerAction="click"
                    class="tax-info-popover"
                  >
                    <ng-template>
                      <div class="popover-body tax-popover-body" data-testid="annual-tax-info-popover">
                        <p class="popover-item">
                          <strong>Cómo funciona:</strong> compara tus movimientos confirmados del año
                          (1 ene 00:00 a 31 dic 23:59, hora Colombia) frente al tope oficial DIAN de 1.400 UVT
                          @if (tax.uvtVerified && tax.thresholdMinor !== null) {
                            ({{ formatCopMinor(tax.thresholdMinor) }} en {{ tax.taxYear }}).
                          } @else {
                            (año {{ tax.taxYear }}).
                          }
                        </p>
                        <p class="popover-item">
                          <strong>Entradas bancarias (Art. 594-3 lit. c E.T.):</strong> suma ingresos y
                          consignaciones confirmadas en cuentas bancarias (incluidas cuentas archivadas y
                          transferencias entre cuentas del mismo titular). <strong>No suma Efectivo</strong>,
                          pendientes ni anulados.
                        </p>
                        <p class="popover-item">
                          <strong>Tarjeta de crédito (Art. 594-3 lit. a E.T.):</strong> suma compras confirmadas
                          en tarjetas de crédito (incluidas archivadas) menos devoluciones.
                          <strong>No suma pagos/abonos a la tarjeta</strong>.
                        </p>
                        <p class="popover-item">
                          <strong>Alcance:</strong> indicador informativo según lo registrado en la app; no
                          sustituye certificados bancarios ni asesoría contable.
                        </p>
                      </div>
                    </ng-template>
                  </ion-popover>

                  <!-- Bar 1: Entradas bancarias (sin Efectivo) -->
                  <div class="tax-section" data-testid="bank-consignments-tax-section">
                    <div class="tax-section-head">
                      <span class="tax-section-label">Entradas bancarias (sin Efectivo)</span>
                      @if (tax.uvtVerified && tax.bankConsignmentsProgressPercent !== null) {
                        <span
                          class="pill-badge tabular-nums"
                          [class.primary]="(tax.bankConsignmentsProgressPercent ?? 0) < 75"
                          [class.warning]="(tax.bankConsignmentsProgressPercent ?? 0) >= 75 && !tax.bankConsignmentsExceeded"
                          [class.expense]="tax.bankConsignmentsExceeded"
                          data-testid="annual-tax-percent"
                        >
                          {{ formatTaxPercent(tax.bankConsignmentsProgressPercent ?? 0) }}%
                        </span>
                      }
                    </div>

                    @if (tax.uvtVerified && tax.thresholdMinor !== null) {
                      <div
                        class="tax-bar-track"
                        role="progressbar"
                        aria-valuemin="0"
                        aria-valuemax="100"
                        [attr.aria-valuenow]="clampedTaxPercent(tax.bankConsignmentsProgressPercent ?? 0)"
                        [attr.aria-label]="
                          'Avance informativo de entradas bancarias año gravable ' +
                          tax.taxYear +
                          ' frente a referencia de ' +
                          tax.thresholdUvt +
                          ' UVT (sin Efectivo)'
                        "
                        data-testid="annual-tax-progressbar"
                      >
                        <div
                          class="tax-bar-fill"
                          [class.warn]="(tax.bankConsignmentsProgressPercent ?? 0) >= 75 && !tax.bankConsignmentsExceeded"
                          [class.exceeded]="tax.bankConsignmentsExceeded"
                          [style.width.%]="clampedTaxPercent(tax.bankConsignmentsProgressPercent ?? 0)"
                        ></div>
                      </div>

                      <div class="tax-figures tabular-nums">
                        <span>
                          <strong>{{ formatCopMinor(tax.estimatedBankConsignmentsMinor ?? 0) }}</strong>
                          de {{ formatCopMinor(tax.thresholdMinor) }} ({{ tax.thresholdUvt }} UVT)
                        </span>
                        <span class="tax-remaining" [class.exceeded]="tax.bankConsignmentsExceeded">
                          @if (tax.bankConsignmentsExceeded) {
                            Supera referencia de {{ tax.thresholdUvt }} UVT en entradas bancarias
                          } @else {
                            Margen frente a referencia: {{ formatCopMinor(tax.bankConsignmentsRemainingMinor ?? 0) }}
                          }
                        </span>
                      </div>
                    } @else {
                      <div class="tax-figures tabular-nums">
                        <span>
                          Entradas bancarias {{ tax.taxYear }}:
                          <strong>{{ formatCopMinor(tax.estimatedBankConsignmentsMinor ?? 0) }}</strong>
                        </span>
                        <span class="tax-remaining">UVT oficial pendiente de resolución definitiva DIAN</span>
                      </div>
                    }
                  </div>

                  <!-- Bar 2: Consumos tarjeta de crédito -->
                  <div class="tax-section tax-section-divider" data-testid="credit-card-tax-section">
                    <div class="tax-section-head">
                      <span class="tax-section-label">Consumos tarjeta de crédito</span>
                      @if (tax.uvtVerified && tax.creditCardProgressPercent !== null && tax.creditCardProgressPercent !== undefined) {
                        <span
                          class="pill-badge tabular-nums"
                          [class.primary]="tax.creditCardProgressPercent < 75"
                          [class.warning]="tax.creditCardProgressPercent >= 75 && !tax.creditCardExceeded"
                          [class.expense]="!!tax.creditCardExceeded"
                          data-testid="credit-card-tax-percent"
                        >
                          {{ formatTaxPercent(tax.creditCardProgressPercent) }}%
                        </span>
                      }
                    </div>

                    @if (tax.uvtVerified && tax.thresholdMinor !== null) {
                      <div
                        class="tax-bar-track"
                        role="progressbar"
                        aria-valuemin="0"
                        aria-valuemax="100"
                        [attr.aria-valuenow]="clampedTaxPercent(tax.creditCardProgressPercent ?? 0)"
                        [attr.aria-label]="
                          'Avance informativo de consumos con tarjeta de crédito año gravable ' +
                          tax.taxYear +
                          ' frente a referencia de ' +
                          tax.thresholdUvt +
                          ' UVT'
                        "
                        data-testid="credit-card-tax-progressbar"
                      >
                        <div
                          class="tax-bar-fill"
                          [class.warn]="(tax.creditCardProgressPercent ?? 0) >= 75 && !tax.creditCardExceeded"
                          [class.exceeded]="!!tax.creditCardExceeded"
                          [style.width.%]="clampedTaxPercent(tax.creditCardProgressPercent ?? 0)"
                        ></div>
                      </div>

                      <div class="tax-figures tabular-nums">
                        <span>
                          <strong>{{ formatCopMinor(tax.creditCardConsumptionMinor ?? 0) }}</strong>
                          de {{ formatCopMinor(tax.thresholdMinor) }} ({{ tax.thresholdUvt }} UVT)
                        </span>
                        <span class="tax-remaining" [class.exceeded]="!!tax.creditCardExceeded">
                          @if (tax.creditCardExceeded) {
                            Supera referencia de {{ tax.thresholdUvt }} UVT en consumos con tarjeta de crédito
                          } @else {
                            Margen frente a referencia:
                            {{ formatCopMinor(tax.creditCardRemainingMinor ?? tax.thresholdMinor) }}
                          }
                        </span>
                      </div>
                    } @else {
                      <div class="tax-figures tabular-nums">
                        <span>
                          Consumos tarjeta de crédito {{ tax.taxYear }}:
                          <strong>{{ formatCopMinor(tax.creditCardConsumptionMinor ?? 0) }}</strong>
                        </span>
                        <span class="tax-remaining">UVT oficial pendiente de resolución definitiva DIAN</span>
                      </div>
                    }
                  </div>

                  @if (openPendingForTaxYear() > 0) {
                    <p class="tax-meta warn tabular-nums" data-testid="annual-tax-pending-warning">
                      Hay {{ openPendingForTaxYear() }} pendiente(s) sin confirmar en {{ tax.taxYear }}.
                    </p>
                  }

                  <button
                    type="button"
                    class="tax-detail-toggle"
                    (click)="taxDetailsOpen.set(!taxDetailsOpen())"
                    [attr.aria-expanded]="taxDetailsOpen()"
                    data-testid="annual-tax-detail-toggle"
                  >
                    <span>{{ taxDetailsOpen() ? 'Ocultar detalle y alcance legal' : 'Ver desglose y alcance legal' }}</span>
                    <ion-icon [name]="taxDetailsOpen() ? 'chevron-up-outline' : 'chevron-down-outline'"></ion-icon>
                  </button>

                  @if (taxDetailsOpen()) {
                    <div class="tax-details-panel" data-testid="annual-tax-details">
                      @if (tax.byBankBreakdown.length > 0) {
                        <div class="tax-banks">
                          @for (b of tax.byBankBreakdown; track b.bankCode) {
                            <div class="tax-bank-row tabular-nums">
                              <span>{{ b.bankName }} ({{ b.transactionCount }})</span>
                              <strong>{{ formatCopMinor(b.amountMinor) }}</strong>
                            </div>
                          }
                        </div>
                      } @else {
                        <p class="tax-meta">Aún no hay entradas bancarias confirmadas en {{ tax.taxYear }}.</p>
                      }

                      <p class="tax-meta tabular-nums">
                        Ingresos reales bancarios: <strong>{{ formatCopMinor(tax.totalIncomeMinor) }}</strong>
                        @if ((tax.bankSelfTransfersCreditMinor ?? 0) > 0) {
                          · Traslados propios incluidos: <strong>{{ formatCopMinor(tax.bankSelfTransfersCreditMinor ?? 0) }}</strong>
                        }
                      </p>
                      <p class="tax-meta tabular-nums" data-testid="credit-card-tax-meta">
                        Compras con tarjeta de crédito: <strong>{{ tax.creditCardTransactionCount ?? 0 }}</strong>
                        @if ((tax.creditCardRefundsMinor ?? 0) > 0) {
                          · Devoluciones descontadas: <strong>{{ formatCopMinor(tax.creditCardRefundsMinor ?? 0) }}</strong>
                        }
                      </p>
                      @if (tax.pendingIncomeCount > 0) {
                        <p class="tax-meta warn tabular-nums">
                          No incluye {{ tax.pendingIncomeCount }} ingreso(s) en estado Pendiente sin confirmar.
                        </p>
                      }

                      <div class="tax-drilldown-actions">
                        <ion-button
                          size="small"
                          fill="outline"
                          (click)="navigateToAnnualIncomes(tax.taxYear)"
                          data-testid="view-annual-incomes-btn"
                        >
                          <ion-icon slot="start" name="document-text-outline"></ion-icon>
                          Ver ingresos de {{ tax.taxYear }}
                        </ion-button>
                        <ion-button
                          size="small"
                          fill="outline"
                          (click)="navigateToAnnualCreditCardConsumptions(tax.taxYear)"
                          data-testid="view-annual-cc-btn"
                        >
                          <ion-icon slot="start" name="document-text-outline"></ion-icon>
                          Consumos TC {{ tax.taxYear }}
                        </ion-button>
                      </div>

                      <p class="tax-disclaimer">
                        <strong>Aviso informativo:</strong> Estos topes corresponden al <strong>año gravable {{ tax.taxYear }}</strong>
                        (1 de enero 00:00 al 31 de diciembre 23:59, hora Colombia). La barra de <strong>entradas bancarias</strong>
                        (<strong>Art. 594-3 lit. c E.T.</strong>) suma ingresos y consignaciones confirmadas en cuentas bancarias
                        (incluidas cuentas archivadas y <strong>transferencias entre cuentas del mismo titular</strong>, sin incluir
                        <strong>Efectivo</strong>). La barra de <strong>consumos con tarjeta de crédito</strong>
                        (<strong>Art. 594-3 lit. a E.T.</strong>) suma compras confirmadas en tarjetas activas y archivadas menos
                        devoluciones, sin sumar pagos o abonos a la tarjeta. Conserva tus extractos para demostrar traslados propios.
                        <strong>Este indicador no determina si estás obligado o no a declarar renta</strong> ni sustituye
                        certificados bancarios o asesoría contable ({{ tax.normativeSource }}).
                      </p>
                    </div>
                  }
                </ion-card-content>
              </ion-card>
            }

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
      ion-popover.tax-info-popover {
        --width: min(328px, calc(100vw - 32px));
      }
      .tax-popover-body {
        display: flex;
        flex-direction: column;
        gap: 8px;
        font-size: 12.5px;
        line-height: 1.42;
      }
      .popover-item {
        margin: 0;
      }
      .hero-amount {
        margin: 10px 0 0;
        font-size: 34px;
        font-weight: 800;
        letter-spacing: -0.02em;
        line-height: 1.1;
      }
      .hero-actions {
        margin-top: 14px;
      }
      .hero-action-btn {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        min-height: 38px;
        padding: 7px 14px;
        border-radius: 999px;
        border: 1px solid rgba(255, 255, 255, 0.35);
        background: rgba(255, 255, 255, 0.16);
        color: #ffffff;
        font-size: 13px;
        font-weight: 600;
        cursor: pointer;
      }
      .error-banner {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 10px;
        flex-wrap: wrap;
        padding: 12px 14px;
        margin-bottom: 12px;
        border-radius: 14px;
        background: var(--app-expense-soft);
        color: var(--ion-text-color);
        font-size: 13px;
      }
      .error-banner-text {
        display: flex;
        align-items: center;
        gap: 8px;
      }
      .error-banner-text ion-icon {
        font-size: 18px;
        color: var(--app-expense);
        flex-shrink: 0;
      }
      .welcome-desc {
        margin: 0 0 14px;
        font-size: 13.5px;
        line-height: 1.45;
        color: var(--app-text-secondary);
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
      .tax-card ion-card-content {
        padding: 14px 16px;
      }
      .tax-head {
        display: flex;
        align-items: flex-start;
        justify-content: space-between;
        gap: 8px;
      }
      .tax-head-main {
        min-width: 0;
        flex: 1;
      }
      .tax-title-row {
        display: flex;
        align-items: center;
        gap: 4px;
      }
      .tax-info-btn {
        color: var(--app-text-secondary);
        cursor: pointer;
        align-items: center;
        justify-content: center;
        border-radius: 999px;
        padding: 3px;
      }
      .tax-info-btn:hover,
      .tax-info-btn:focus-visible {
        color: var(--ion-color-primary);
      }
      .tax-title {
        display: block;
        font-size: 14px;
        font-weight: 700;
        color: var(--ion-text-color);
      }
      .tax-sub {
        display: block;
        font-size: 11.5px;
        color: var(--app-text-secondary);
        margin-top: 2px;
      }
      .tax-section {
        margin-top: 12px;
      }
      .tax-section-divider {
        padding-top: 12px;
        border-top: 1px solid var(--app-border-subtle);
      }
      .tax-section-head {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
      }
      .tax-section-label {
        font-size: 12.5px;
        font-weight: 600;
        color: var(--ion-text-color);
      }
      .tax-bar-track {
        width: 100%;
        height: 10px;
        border-radius: 999px;
        background: var(--app-surface-subtle);
        overflow: hidden;
        margin: 8px 0;
      }
      .tax-bar-fill {
        height: 100%;
        border-radius: 999px;
        background: var(--ion-color-primary);
        transition: width 0.25s ease;
      }
      .tax-bar-fill.warn {
        background: var(--app-warning);
      }
      .tax-bar-fill.exceeded {
        background: var(--app-expense);
      }
      .tax-figures {
        display: flex;
        flex-direction: column;
        gap: 3px;
        font-size: 12.5px;
        color: var(--ion-text-color);
      }
      .tax-remaining {
        font-size: 12px;
        color: var(--app-text-secondary);
      }
      .tax-remaining.exceeded {
        color: var(--app-expense);
        font-weight: 600;
      }
      .tax-detail-toggle {
        margin-top: 10px;
        width: 100%;
        min-height: 36px;
        display: flex;
        align-items: center;
        justify-content: space-between;
        background: transparent;
        border: 0;
        border-top: 1px solid var(--app-border-subtle);
        padding: 8px 0 0;
        font-size: 12.5px;
        font-weight: 600;
        color: var(--ion-color-primary);
        cursor: pointer;
      }
      .tax-details-panel {
        margin-top: 10px;
        display: flex;
        flex-direction: column;
        gap: 8px;
      }
      .tax-drilldown-actions {
        display: flex;
        flex-wrap: wrap;
        gap: 8px;
        margin: 4px 0;
      }
      .tax-banks {
        display: flex;
        flex-direction: column;
        gap: 4px;
        padding: 8px 10px;
        border-radius: 10px;
        background: var(--app-surface-subtle);
      }
      .tax-bank-row {
        display: flex;
        justify-content: space-between;
        font-size: 12.5px;
      }
      .tax-meta {
        margin: 0;
        font-size: 12px;
        color: var(--app-text-secondary);
      }
      .tax-meta.warn {
        color: var(--app-warning);
      }
      .tax-disclaimer {
        margin: 2px 0 0;
        font-size: 11.5px;
        line-height: 1.45;
        color: var(--app-text-secondary);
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
  private readonly theme = inject(ThemeService);
  private readonly router = inject(Router);
  private sub?: Subscription;
  private barChart?: Chart;
  private doughnutChart?: Chart;
  private chartTimer?: ReturnType<typeof setTimeout>;

  @ViewChild('barCanvas') barCanvas?: ElementRef<HTMLCanvasElement>;
  @ViewChild('doughnutCanvas') doughnutCanvas?: ElementRef<HTMLCanvasElement>;

  private readonly initialBogota = bogotaCurrentYearMonth();
  readonly selectedYear = signal(this.initialBogota.year);
  readonly selectedMonth = signal(this.initialBogota.month);
  readonly summary = signal<DashboardSummary | null>(null);
  readonly annualTaxSummary = signal<AnnualIncomeTaxSummary | null>(null);
  readonly taxDetailsOpen = signal<boolean>(false);
  readonly openPendingCount = signal<number>(0);
  readonly openPendingForTaxYear = signal<number>(0);
  readonly loading = signal<boolean>(false);
  readonly loadError = signal<string | null>(null);

  readonly formatCopMinor = formatCopMinor;
  readonly formatAccountLabel = formatAccountLabel;
  readonly accountTypeLabel = accountTypeLabel;
  readonly bankShortCode = bankShortCode;

  constructor() {
    addIcons({
      addOutline,
      alertCircleOutline,
      chevronBackOutline,
      chevronDownOutline,
      chevronForwardOutline,
      chevronUpOutline,
      documentTextOutline,
      notificationsOutline,
      informationCircleOutline,
      pieChartOutline,
      refreshOutline,
      walletOutline,
    });
    effect(() => {
      // Re-draw doughnut center text colors when dark mode toggles.
      this.theme.isDark();
      if (this.summary()) {
        this.scheduleRenderCharts();
      }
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

  openQuickCreateTransaction(): void {
    void this.router.navigate(['/tabs/transactions'], {
      queryParams: { openCreate: '1' },
    });
  }

  navigateToTransactions(params: Record<string, string>): void {
    void this.router.navigate(['/tabs/transactions'], {
      queryParams: { ...params, resetFilters: '1' },
    });
  }

  navigateToPeriodTransactions(params: { type?: string; categoryId?: string }): void {
    const bounds = monthBoundsUtc(this.selectedYear(), this.selectedMonth());
    const fromDate = toDateInputValue(bounds.fromUtcMillis);
    const toDate = toDateInputValue(bounds.toUtcMillis);
    const query: Record<string, string> = { fromDate, toDate };
    if (params.type) query['type'] = params.type;
    if (params.categoryId) query['categoryId'] = params.categoryId;
    this.navigateToTransactions(query);
  }

  navigateToAnnualIncomes(taxYear: number): void {
    this.navigateToTransactions({
      type: 'INCOME',
      status: 'CONFIRMED',
      fromDate: `${taxYear}-01-01`,
      toDate: `${taxYear}-12-31`,
      includeArchived: '1',
    });
  }

  navigateToAnnualCreditCardConsumptions(taxYear: number): void {
    this.navigateToTransactions({
      accountType: 'CREDIT_CARD',
      types: 'EXPENSE,REFUND',
      status: 'CONFIRMED',
      fromDate: `${taxYear}-01-01`,
      toDate: `${taxYear}-12-31`,
      includeArchived: '1',
    });
  }

  navigateToCategory(categoryId: string): void {
    if (categoryId === 'uncategorized') {
      this.navigateToPeriodTransactions({ type: 'EXPENSE' });
      return;
    }
    this.navigateToPeriodTransactions({ categoryId });
  }

  clampedTaxPercent(percent: number | null): number {
    if (percent === null || !Number.isFinite(percent)) return 0;
    return Math.max(0, Math.min(100, Number(percent.toFixed(1))));
  }

  formatTaxPercent(percent: number | null): string {
    if (percent === null || !Number.isFinite(percent)) return '0';
    return percent >= 10 || percent === 0 ? percent.toFixed(1).replace('.', ',') : percent.toFixed(1).replace('.', ',');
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
    if (this.chartTimer) {
      clearTimeout(this.chartTimer);
      this.chartTimer = undefined;
    }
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
    this.loading.set(true);
    this.loadError.set(null);
    try {
      const bounds = monthBoundsUtc(this.selectedYear(), this.selectedMonth());
      const targetTaxYear = this.selectedYear();
      const [data, pendingCount, taxSummary, pendingEvents] = await Promise.all([
        this.bridge.getDashboard(bounds),
        this.bridge.getOpenPendingCount(),
        this.bridge.getAnnualIncomeTaxSummary(targetTaxYear),
        this.bridge.getPendingNotificationEvents().catch(() => []),
      ]);
      const pendingInYear = pendingEvents.filter((ev) => {
        const y = new Date(ev.postedAtUtcMillis - 5 * 60 * 60 * 1000).getUTCFullYear();
        return y === targetTaxYear;
      }).length;
      this.openPendingForTaxYear.set(pendingInYear);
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
      this.annualTaxSummary.set(taxSummary);
      this.scheduleRenderCharts();
    } catch (err) {
      this.loadError.set(err instanceof Error ? err.message : 'No se pudo cargar el resumen financiero.');
    } finally {
      this.loading.set(false);
    }
  }

  private scheduleRenderCharts(): void {
    if (this.chartTimer) {
      clearTimeout(this.chartTimer);
    }
    this.chartTimer = setTimeout(() => {
      this.chartTimer = undefined;
      this.renderCharts();
    }, 0);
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
