import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  IonBadge,
  IonContent,
  IonHeader,
  IonIcon,
  IonItem,
  IonLabel,
  IonList,
  IonTitle,
  IonToggle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import {
  bagHandleOutline,
  carOutline,
  cashOutline,
  checkmarkDoneOutline,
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
  storefrontOutline,
  swapHorizontalOutline,
  trendingUpOutline,
  walletOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import { Category, ClassificationRule } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { ThemeService } from '../../core/services/theme.service';
import { EmptyStateComponent } from '../../shared/components/empty-state.component';
import { priorityLabel } from '../../shared/utils/format.utils';

@Component({
  selector: 'app-settings',
  standalone: true,
  imports: [
    CommonModule,
    RouterLink,
    EmptyStateComponent,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonContent,
    IonList,
    IonItem,
    IonIcon,
    IonLabel,
    IonBadge,
    IonToggle,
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
            <ion-item button [detail]="true" routerLink="/onboarding" [queryParams]="{ returnTo: '/tabs/settings' }">
              <div class="tool-icon primary" slot="start">
                <ion-icon name="notifications-outline"></ion-icon>
              </div>
              <ion-label>
                <h2>Bancos y notificaciones</h2>
                <p>Permisos, canales bancarios y pendientes</p>
              </ion-label>
              @if (openPendingCount() > 0) {
                <ion-badge color="warning" slot="end" class="tabular-nums" data-testid="settings-pending-badge">
                  {{ openPendingCount() }}
                </ion-badge>
              }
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
    `,
  ],
})
export class SettingsPage implements OnInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  readonly theme = inject(ThemeService);
  private sub?: Subscription;

  readonly rules = signal<ClassificationRule[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly openPendingCount = signal<number>(0);
  readonly priorityLabel = priorityLabel;

  constructor() {
    addIcons({
      notificationsOutline,
      swapHorizontalOutline,
      cloudUploadOutline,
      checkmarkDoneOutline,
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
